package com.pairup.chat.service;

import com.pairup.chat.dto.DmSendRequest;
import com.pairup.chat.dto.MessagePage;
import com.pairup.chat.dto.MessageResponse;
import com.pairup.chat.entity.Conversation;
import com.pairup.chat.entity.DirectMessage;
import com.pairup.chat.repository.ConversationRepository;
import com.pairup.chat.repository.DirectMessageRepository;
import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gửi tin, xem lịch sử (kể cả lấy bù sau khi mất kết nối), và đánh dấu đã đọc.
 *
 * NGUYÊN TẮC: tin nhắn LƯU VÀO CSDL TRƯỚC, đẩy qua WebSocket SAU (DmEventPublisher chạy sau khi giao dịch commit). WebSocket không đảm
 * bảo giao tin (người nhận có thể đang rớt mạng), nên CSDL mới là nguồn sự thật; app nối lại thì lấy bù tin đã lỡ bằng API lịch sử.
 */
@Service
public class MessageService {

    private static final int MAX_CONTENT = 1000;
    private static final int MAX_CLIENT_MSG_ID = 40;
    private static final Pattern CLIENT_MSG_ID = Pattern.compile("^[A-Za-z0-9_-]+$");
    private static final int DEFAULT_PAGE = 30;
    private static final int MAX_PAGE = 100;

    private final ConversationService conversationService;
    private final ConversationRepository conversations;
    private final DirectMessageRepository messages;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher events;

    @Value("${pairup.rate-limit.dm-send-per-10s:20}") private int sendPer10s;
    @Value("${pairup.rate-limit.dm-typing-per-10s:20}") private int typingPer10s;

    public MessageService(ConversationService conversationService, ConversationRepository conversations,
                          DirectMessageRepository messages, RateLimiter rateLimiter, ApplicationEventPublisher events) {
        this.conversationService = conversationService;
        this.conversations = conversations;
        this.messages = messages;
        this.rateLimiter = rateLimiter;
        this.events = events;
    }

    /**
     * GỬI TIN (lõi của /app/dm/send). Các bước:
     * 1. Kiểm tra hình thức: có conversationId, clientMsgId đúng dạng, nội dung 1 đến 1000 ký tự (cắt khoảng trắng hai đầu, không chứa ký tự NUL).
     * 2. Giới hạn tần suất theo NGƯỜI GỬI (mặc định 20 tin mỗi 10 giây), chống tràn tin.
     * 3. Người gửi phải thuộc cuộc trò chuyện (người gửi lấy từ KẾT NỐI đã xác thực, không từ nội dung tin). Không thì NOT_FOUND.
     * 4. Hai người không đang chặn nhau (một chiều nào cũng tính), nếu không thì 403 BLOCKED.
     * 5. Ghi tin kiểu "thêm nếu chưa có" theo (người gửi, clientMsgId): gửi lại cùng mã không tạo tin thứ hai, và hai yêu cầu cùng mã
     *    đến cùng lúc cũng chỉ ra một tin. Gửi lại thì trả đúng tin đã có (ACK lại), không đẩy lần nữa cho người nhận.
     *    Cùng clientMsgId nhưng ở cuộc trò chuyện KHÁC thì 409: app đang dùng lại mã sai cách.
     * 6. Cập nhật mốc "tin mới nhất" của cuộc trò chuyện, phát sự kiện để đẩy xuống app SAU KHI commit.
     */
    @Transactional
    public MessageResponse send(Long me, DmSendRequest req) {
        String content = validate(req);
        rateLimiter.check("rl:dm-send:user:" + me, sendPer10s, Duration.ofSeconds(10));

        Conversation conv = conversationService.requireMember(me, req.conversationId());
        Long peer = conv.peerOf(me);
        if (conversationService.isBlocked(me, peer)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BLOCKED", "Không thể nhắn tin trong cuộc trò chuyện này");
        }

        int inserted = messages.insertIfAbsent(conv.getId(), me, content, req.clientMsgId());
        DirectMessage row = messages.findBySenderIdAndClientMsgId(me, req.clientMsgId()).orElseThrow();
        if (!row.getConversationId().equals(conv.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "CLIENT_MSG_ID_REUSED",
                    "clientMsgId này đã được dùng cho một tin ở cuộc trò chuyện khác");
        }

        MessageResponse dto = MessageResponse.from(row);
        if (inserted == 1) {
            conversations.touchLastMessage(conv.getId(), row.getCreatedAt());
        }
        events.publishEvent(new MessageSentEvent(dto, peer, inserted == 0));
        return dto;
    }

    /**
     * BÁO "ĐANG NHẬP" (lõi của /app/dm/typing): đẩy một sự kiện TYPING tức thời cho người kia, không lưu gì. Khác gửi tin ở chỗ lỗi thì
     * IM LẶNG bỏ qua (đang bị chặn, gửi quá nhanh: một chỉ báo mất đi không đáng làm phiền ai), trừ khi cuộc trò chuyện không tồn tại hoặc không
     * thuộc về mình (NOT_FOUND, như mọi API khác) hoặc thiếu conversationId. Giới hạn tần suất theo người gửi (mặc định 20 lần mỗi 10 giây).
     */
    public void typing(Long me, Long conversationId) {
        if (conversationId == null) {
            throw invalid("Thiếu conversationId");
        }
        Conversation conv = conversationService.requireMember(me, conversationId);
        try {
            rateLimiter.check("rl:dm-typing:user:" + me, typingPer10s, Duration.ofSeconds(10));
        } catch (ApiException tooFast) {
            return;
        }
        Long peer = conv.peerOf(me);
        if (conversationService.isBlocked(me, peer)) {
            return;
        }
        events.publishEvent(new TypingEvent(conv.getId(), me, peer));
    }

    /** Kiểm tra hình thức yêu cầu gửi tin, trả nội dung đã cắt khoảng trắng hai đầu. */
    private static String validate(DmSendRequest req) {
        if (req == null || req.conversationId() == null) {
            throw invalid("Thiếu conversationId");
        }
        String id = req.clientMsgId();
        if (id == null || id.isEmpty() || id.length() > MAX_CLIENT_MSG_ID || !CLIENT_MSG_ID.matcher(id).matches()) {
            throw invalid("clientMsgId gồm chữ, số, gạch ngang, gạch dưới, dài 1 đến 40 ký tự");
        }
        String content = req.content() == null ? "" : req.content().strip();
        if (content.isEmpty() || content.length() > MAX_CONTENT || content.indexOf('\u0000') >= 0) {
            throw invalid("Nội dung tin nhắn từ 1 đến 1000 ký tự");
        }
        return content;
    }

    /**
     * LỊCH SỬ TIN NHẮN, ba cách dùng (before và after không dùng cùng lúc):
     * - không tham số : trang tin MỚI NHẤT, mới nhất trước (mở màn chat).
     * - before = N    : trang tin CŨ HƠN tin số N, mới nhất trước (cuộn lên xem thêm).
     * - after = N     : các tin MỚI HƠN tin số N, CŨ NHẤT TRƯỚC (LẤY BÙ sau khi mất kết nối: app giữ mã tin lớn nhất đã có).
     * limit mặc định 30, tối đa 100. Lấy limit + 1 dòng để biết còn nữa không (hasMore) mà không phải đếm.
     */
    @Transactional(readOnly = true)
    public MessagePage history(Long me, Long conversationId, Long before, Long after, Integer limit) {
        int size = limit == null ? DEFAULT_PAGE : limit;
        if (size < 1 || size > MAX_PAGE) {
            throw invalid("limit từ 1 đến 100");
        }
        if (before != null && after != null) {
            throw invalid("Chỉ dùng một trong hai: before hoặc after");
        }
        conversationService.requireMember(me, conversationId);

        Pageable page = PageRequest.of(0, size + 1);
        List<DirectMessage> rows;
        if (after != null) {
            rows = messages.findByConversationIdAndIdGreaterThanOrderByIdAsc(conversationId, after, page);
        } else if (before != null) {
            rows = messages.findByConversationIdAndIdLessThanOrderByIdDesc(conversationId, before, page);
        } else {
            rows = messages.findByConversationIdOrderByIdDesc(conversationId, page);
        }
        boolean hasMore = rows.size() > size;
        List<DirectMessage> pageRows = hasMore ? rows.subList(0, size) : rows;
        return new MessagePage(pageRows.stream().map(MessageResponse::from).toList(), hasMore);
    }

    /**
     * BÁO ĐÃ ĐỌC. Đánh dấu mọi tin của NGƯỜI KIA có mã không vượt {@code upTo} mà chưa đọc (tin của chính mình không bị đụng vào),
     * rồi báo cho người kia biết (sự kiện READ) để họ hiện dấu đã xem. Gọi lặp lại trả 0 và không báo lại. Trả số tin vừa đánh dấu.
     */
    @Transactional
    public int markRead(Long me, Long conversationId, Long upTo) {
        if (upTo == null || upTo < 1) {
            throw invalid("upToMessageId phải là số dương");
        }
        Conversation conv = conversationService.requireMember(me, conversationId);
        int count = messages.markRead(conv.getId(), me, upTo);
        if (count > 0) {
            events.publishEvent(new MessagesReadEvent(conv.getId(), me, conv.peerOf(me), upTo));
        }
        return count;
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
