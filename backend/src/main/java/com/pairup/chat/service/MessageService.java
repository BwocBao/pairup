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
import com.pairup.common.storage.ImageStorage;
import com.pairup.common.storage.ImageStorageException;
import com.pairup.user.service.AvatarImageProcessor;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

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

    private static final Logger log = LoggerFactory.getLogger(MessageService.class);

    private final ConversationService conversationService;
    private final ConversationRepository conversations;
    private final DirectMessageRepository messages;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher events;
    private final AvatarImageProcessor images;
    private final ImageStorage storage;
    private final TransactionTemplate tx;

    @Value("${pairup.rate-limit.dm-send-per-10s:20}") private int sendPer10s;
    @Value("${pairup.rate-limit.dm-typing-per-10s:20}") private int typingPer10s;
    @Value("${pairup.rate-limit.dm-image-per-10m:10}") private int imagesPer10m;
    /** Chỉ sửa được tin trong khoảng này kể từ lúc gửi (mặc định 15 phút). Thu hồi thì không giới hạn thời gian. */
    @Value("${pairup.chat.edit-window:PT15M}") private Duration editWindow;

    public MessageService(ConversationService conversationService, ConversationRepository conversations,
                          DirectMessageRepository messages, RateLimiter rateLimiter, ApplicationEventPublisher events,
                          AvatarImageProcessor images, ImageStorage storage, TransactionTemplate tx) {
        this.conversationService = conversationService;
        this.conversations = conversations;
        this.messages = messages;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.images = images;
        this.storage = storage;
        this.tx = tx;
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
        checkClientMsgId(req.clientMsgId());
        return cleanContent(req.content());
    }

    private static void checkClientMsgId(String id) {
        if (id == null || id.isEmpty() || id.length() > MAX_CLIENT_MSG_ID || !CLIENT_MSG_ID.matcher(id).matches()) {
            throw invalid("clientMsgId gồm chữ, số, gạch ngang, gạch dưới, dài 1 đến 40 ký tự");
        }
    }

    /** Nội dung tin chữ: cắt khoảng trắng hai đầu, 1 đến 1000 ký tự, không chứa ký tự NUL. Dùng chung cho gửi tin và sửa tin. */
    private static String cleanContent(String raw) {
        String content = raw == null ? "" : raw.strip();
        if (content.isEmpty() || content.length() > MAX_CONTENT || content.indexOf('\u0000') >= 0) {
            throw invalid("Nội dung tin nhắn từ 1 đến 1000 ký tự");
        }
        return content;
    }

    // ------------------------------------------------------------------ gửi ảnh, sửa, thu hồi

    /** Kết quả lưu một tin ảnh: tin trả về và việc có thực sự ghi dòng mới không (false = gửi trùng, đã có tin từ trước). */
    private record SavedImage(MessageResponse message, boolean inserted) {
    }

    /**
     * GỬI ẢNH (tin loại IMAGE) vào cuộc trò chuyện. Gửi bằng REST (multipart), vì ảnh quá lớn cho khung WebSocket. Các bước:
     * 1. Kiểm tra hình thức: conversationId, clientMsgId (cùng dạng và cùng ý nghĩa chống trùng như tin chữ), có tệp.
     * 2. Giới hạn tần suất theo NGƯỜI GỬI (mặc định 10 ảnh mỗi 10 phút), quá thì 429.
     * 3. Người gửi thuộc cuộc trò chuyện (không thì 404) và hai người không chặn nhau (không thì 403 BLOCKED), như gửi tin chữ.
     * 4. Gửi trùng (cùng clientMsgId đã có tin): trả lại đúng tin đó, KHÔNG tải ảnh lên nữa, ACK lại cho người gửi, không báo lại người nhận.
     * 5. Xử lý ảnh (nhìn nội dung file: JPEG hoặc PNG thật, chặn ảnh bom giải nén, thu nhỏ cạnh dài tối đa 1600 giữ tỉ lệ, xóa EXIF), tải lên kho ảnh
     *    dưới một tên NGẪU NHIÊN (mỗi tin một ảnh riêng, khác ảnh đại diện dùng tên cố định). Lỗi kho ảnh thì 502 và chưa ghi gì.
     * 6. Ghi tin trong một giao dịch ngắn, phát sự kiện giống tin chữ (người nhận nhận MESSAGE, mọi máy của người gửi nhận ACK, thông báo đẩy cho người offline).
     *    Nếu bước 6 thất bại, hoặc hai yêu cầu cùng clientMsgId chạy đua và mình thua, ảnh vừa tải lên bị xóa (không để ảnh mồ côi).
     *
     * Cố ý KHÔNG đặt @Transactional ở cả hàm (cùng lý do với AvatarService): gọi mạng sang kho ảnh có thể mất vài giây, không được giữ kết nối CSDL trong lúc đó.
     */
    public MessageResponse sendImage(Long me, Long conversationId, String clientMsgId, MultipartFile file) {
        if (conversationId == null) {
            throw invalid("Thiếu conversationId");
        }
        checkClientMsgId(clientMsgId);
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", "Thiếu tệp ảnh");
        }
        rateLimiter.check("rl:dm-image:user:" + me, imagesPer10m, Duration.ofMinutes(10));

        Conversation conv = conversationService.requireMember(me, conversationId);
        Long peer = conv.peerOf(me);
        if (conversationService.isBlocked(me, peer)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BLOCKED", "Không thể nhắn tin trong cuộc trò chuyện này");
        }

        DirectMessage existing = messages.findBySenderIdAndClientMsgId(me, clientMsgId).orElse(null);
        if (existing != null) {
            if (!existing.getConversationId().equals(conv.getId())) {
                throw new ApiException(HttpStatus.CONFLICT, "CLIENT_MSG_ID_REUSED", "clientMsgId này đã được dùng cho một tin ở cuộc trò chuyện khác");
            }
            MessageResponse dto = MessageResponse.from(existing);
            events.publishEvent(new MessageSentEvent(dto, peer, true));
            return dto;
        }

        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (java.io.IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", "Không đọc được tệp tải lên");
        }
        byte[] jpeg = images.toScreenshotJpeg(raw);   // cùng cách xử lý với ảnh chụp màn hình góp ý: giữ tỉ lệ, cạnh dài tối đa 1600

        String name = "chat/" + conv.getId() + "/" + java.util.UUID.randomUUID();
        String url;
        try {
            url = storage.upload(name, jpeg);
        } catch (ImageStorageException e) {
            log.warn("Không tải được ảnh chat của người dùng {} lên kho ảnh: {}", me, e.toString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IMAGE_UPLOAD_FAILED", "Không tải được ảnh lên, vui lòng thử lại sau");
        }

        SavedImage saved;
        try {
            saved = tx.execute(status -> {
                int inserted = messages.insertImageIfAbsent(conv.getId(), me, clientMsgId, url, name);
                DirectMessage row = messages.findBySenderIdAndClientMsgId(me, clientMsgId).orElseThrow();
                if (!row.getConversationId().equals(conv.getId())) {
                    throw new ApiException(HttpStatus.CONFLICT, "CLIENT_MSG_ID_REUSED", "clientMsgId này đã được dùng cho một tin ở cuộc trò chuyện khác");
                }
                MessageResponse dto = MessageResponse.from(row);
                if (inserted == 1) {
                    conversations.touchLastMessage(conv.getId(), row.getCreatedAt());
                }
                events.publishEvent(new MessageSentEvent(dto, peer, inserted == 0));
                return new SavedImage(dto, inserted == 1);
            });
        } catch (RuntimeException e) {
            deleteQuietly(name);
            throw e;
        }
        if (!saved.inserted()) {
            deleteQuietly(name);   // thua cuộc đua gửi trùng: tin kia đã có ảnh riêng của nó
        }
        return saved.message();
    }

    /**
     * SỬA TIN CHỮ của mình. Các bước:
     * 1. Nội dung mới đúng như khi gửi tin (1 đến 1000 ký tự); giới hạn tần suất theo người sửa (cùng mức với gửi tin).
     * 2. Người sửa thuộc cuộc trò chuyện (không thì 404); hai người không chặn nhau (không thì 403 BLOCKED).
     * 3. Tin phải thuộc cuộc trò chuyện này (không thì 404 NOT_FOUND), là CỦA MÌNH (không thì 403 NOT_SENDER), chưa thu hồi (409 MESSAGE_DELETED),
     *    là tin chữ (409 NOT_EDITABLE, ảnh không sửa được) và còn trong thời hạn sửa kể từ lúc gửi (409 EDIT_WINDOW_PASSED, mặc định 15 phút).
     * 4. Nội dung giống hệt bản hiện tại thì không làm gì (trả lại tin, không đánh dấu "đã chỉnh sửa", không báo ai).
     * 5. Ghi bằng MỘT câu lệnh có điều kiện (kiểm lại các điều kiện trên, nhớ bản gốc ở lần sửa đầu để admin đọc khi có báo cáo, ghi giờ sửa), rồi báo CẢ HAI người
     *    bằng sự kiện MESSAGE_EDITED (mọi thiết bị).
     */
    @Transactional
    public MessageResponse edit(Long me, Long conversationId, Long messageId, String rawContent) {
        String content = cleanContent(rawContent);
        rateLimiter.check("rl:dm-edit:user:" + me, sendPer10s, Duration.ofSeconds(10));
        Conversation conv = conversationService.requireMember(me, conversationId);
        Long peer = conv.peerOf(me);
        if (conversationService.isBlocked(me, peer)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BLOCKED", "Không thể nhắn tin trong cuộc trò chuyện này");
        }
        DirectMessage m = ownMessage(me, conv.getId(), messageId);
        if (m.isDeleted()) {
            throw new ApiException(HttpStatus.CONFLICT, "MESSAGE_DELETED", "Tin nhắn đã được thu hồi");
        }
        if (!DirectMessage.TEXT.equals(m.getType())) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_EDITABLE", "Chỉ sửa được tin chữ, không sửa được ảnh");
        }
        if (content.equals(m.getContent())) {
            return MessageResponse.from(m);
        }
        if (messages.edit(m.getId(), conv.getId(), me, content, Instant.now().minus(editWindow)) == 0) {
            // điều kiện đã đổi giữa lúc đọc và lúc ghi, hoặc quá thời hạn sửa
            DirectMessage now = messages.findByIdAndConversationId(m.getId(), conv.getId()).orElseThrow();
            if (now.isDeleted()) {
                throw new ApiException(HttpStatus.CONFLICT, "MESSAGE_DELETED", "Tin nhắn đã được thu hồi");
            }
            throw new ApiException(HttpStatus.CONFLICT, "EDIT_WINDOW_PASSED", "Chỉ sửa được tin trong " + editWindow.toMinutes() + " phút sau khi gửi");
        }
        MessageResponse dto = MessageResponse.from(messages.findByIdAndConversationId(m.getId(), conv.getId()).orElseThrow());
        events.publishEvent(new MessageChangedEvent(dto, me, peer, false));
        return dto;
    }

    /**
     * THU HỒI (xóa với cả hai bên) tin của mình, chữ hay ảnh, bất kỳ lúc nào (không giới hạn thời gian, và làm được cả khi đang chặn nhau). Các bước:
     * 1. Người thu hồi thuộc cuộc trò chuyện (không thì 404); tin thuộc cuộc trò chuyện này (không thì 404 NOT_FOUND) và là CỦA MÌNH (không thì 403 NOT_SENDER).
     * 2. Đã thu hồi rồi thì trả lại tin đã thu hồi, không làm gì thêm (gọi lặp lại vô hại, không báo lại).
     * 3. XÓA THẬT hay GIỮ LẠI: nếu người kia đã báo cáo mình (bất kỳ báo cáo nào) thì tin có thể là bằng chứng, nên chỉ ẨN khỏi người dùng còn nội dung và ảnh vẫn giữ cho admin
     *    xem; ngược lại xóa thật nội dung (và ảnh trên kho ảnh, làm TRƯỚC khi ghi CSDL: xóa ảnh lỗi thì 502 MESSAGE_DELETE_FAILED và tin giữ nguyên, thử lại được).
     * 4. Đánh dấu thu hồi bằng một câu lệnh có điều kiện, rồi báo CẢ HAI người bằng sự kiện MESSAGE_DELETED. Người dùng không bao giờ nhận lại nội dung đã thu hồi.
     * Không đặt @Transactional ở cả hàm vì có gọi mạng sang kho ảnh (xem sendImage); phần ghi CSDL chạy trong giao dịch ngắn.
     */
    public MessageResponse delete(Long me, Long conversationId, Long messageId) {
        rateLimiter.check("rl:dm-edit:user:" + me, sendPer10s, Duration.ofSeconds(10));
        Conversation conv = conversationService.requireMember(me, conversationId);
        Long peer = conv.peerOf(me);
        DirectMessage m = ownMessage(me, conv.getId(), messageId);
        if (m.isDeleted()) {
            return MessageResponse.from(m);
        }
        boolean keepAsEvidence = messages.hasReport(peer, me);
        if (!keepAsEvidence && DirectMessage.IMAGE.equals(m.getType()) && m.getImageName() != null) {
            try {
                storage.delete(m.getImageName());
            } catch (ImageStorageException e) {
                log.warn("Không xóa được ảnh chat {} của người dùng {}: {}", m.getImageName(), me, e.toString());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "MESSAGE_DELETE_FAILED", "Không xóa được ảnh, vui lòng thử lại sau");
            }
        }
        return tx.execute(status -> {
            boolean changed = messages.markDeleted(m.getId(), conv.getId(), me, !keepAsEvidence) == 1;
            MessageResponse dto = MessageResponse.from(messages.findByIdAndConversationId(m.getId(), conv.getId()).orElseThrow());
            if (changed) {
                events.publishEvent(new MessageChangedEvent(dto, me, peer, true));
            }
            return dto;
        });
    }

    /** Tin {@code messageId} của cuộc trò chuyện, phải là của {@code me}: không có trong cuộc trò chuyện này thì 404, của người kia thì 403 NOT_SENDER. */
    private DirectMessage ownMessage(Long me, Long conversationId, Long messageId) {
        DirectMessage m = messageId == null ? null : messages.findByIdAndConversationId(messageId, conversationId).orElse(null);
        if (m == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tin nhắn");
        }
        if (!m.getSenderId().equals(me)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_SENDER", "Chỉ người gửi mới sửa hoặc thu hồi được tin của mình");
        }
        return m;
    }

    private void deleteQuietly(String name) {
        try {
            storage.delete(name);
        } catch (RuntimeException e) {
            log.warn("Không dọn được ảnh chat {} sau khi gửi thất bại: {}", name, e.toString());
        }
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
