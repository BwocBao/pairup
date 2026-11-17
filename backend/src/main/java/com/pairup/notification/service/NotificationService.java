package com.pairup.notification.service;

import com.pairup.chat.dto.PeerResponse;
import com.pairup.common.error.ApiException;
import com.pairup.notification.dto.NotificationPage;
import com.pairup.notification.dto.NotificationResponse;
import com.pairup.notification.entity.Notification;
import com.pairup.notification.repository.NotificationRepository;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Màn THÔNG BÁO: danh sách (có bộ lọc "Chưa đọc"), đánh dấu đã đọc từng cái và tất cả. Việc GHI thông báo nằm ở nơi sinh ra sự kiện
 * (FriendService: lời mời, đã là bạn, bị từ chối; CallService: cuộc gọi lỡ; LevelUpService: lên trình độ), không ở đây.
 *
 * Mỗi người chỉ thấy thông báo của chính mình (người dùng luôn lấy từ token). Thông báo của người khác báo NOT_FOUND như không tồn tại.
 */
@Service
public class NotificationService {

    private static final int DEFAULT_PAGE = 30;
    private static final int MAX_PAGE = 100;

    private final NotificationRepository notifications;
    private final UserRepository users;
    private final JsonMapper json;

    public NotificationService(NotificationRepository notifications, UserRepository users, JsonMapper json) {
        this.notifications = notifications;
        this.users = users;
        this.json = json;
    }

    /**
     * Một trang thông báo, mới nhất trước. {@code before} = mã của thông báo cuối trang trước (để cuộn xuống xem cũ hơn), bỏ trống thì từ mới nhất.
     * {@code limit} từ 1 đến 100, mặc định 30. Lấy limit + 1 dòng để biết còn nữa không (hasMore) mà không phải đếm.
     * Người gây ra thông báo được nạp bằng MỘT câu truy vấn cho cả trang (không phải mỗi dòng một câu).
     */
    @Transactional(readOnly = true)
    public NotificationPage list(Long me, boolean unreadOnly, Long before, Integer limit) {
        int size = limit == null ? DEFAULT_PAGE : limit;
        if (size < 1 || size > MAX_PAGE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "limit từ 1 đến " + MAX_PAGE);
        }
        List<Notification> rows = notifications.page(me, before == null ? Long.MAX_VALUE : before, unreadOnly, PageRequest.of(0, size + 1));
        boolean hasMore = rows.size() > size;
        List<Notification> pageRows = hasMore ? rows.subList(0, size) : rows;

        List<Long> actorIds = pageRows.stream().map(Notification::getActorId).filter(Objects::nonNull).distinct().toList();
        Map<Long, User> actors = users.findAllById(actorIds).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        List<NotificationResponse> items = pageRows.stream().map(n -> toResponse(n, actors.get(n.getActorId()), json)).toList();
        return new NotificationPage(items, hasMore, notifications.countUnread(me));
    }

    /** Đánh dấu một thông báo là đã đọc. Đã đọc rồi thì không làm gì (vô hại); không phải của mình hoặc không tồn tại thì 404 NOT_FOUND. */
    @Transactional
    public void markRead(Long me, Long id) {
        if (id == null || notifications.markRead(id, me) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy thông báo");
        }
    }

    /** Đánh dấu mọi thông báo chưa đọc của mình là đã đọc (nút "Đánh dấu tất cả đã đọc"). Không có gì chưa đọc thì không làm gì. */
    @Transactional
    public void markAllRead(Long me) {
        notifications.markAllRead(me);
    }

    private static NotificationResponse toResponse(Notification n, User actor, JsonMapper json) {
        PeerResponse who = n.getActorId() == null ? null
                : actor == null ? new PeerResponse(n.getActorId(), "Người dùng", null)
                : new PeerResponse(actor.getId(), actor.getDisplayName(), actor.getAvatarUrl());
        String fromLevel = null;
        String toLevel = null;
        if ("LEVEL_UP".equals(n.getType()) && n.getPayload() != null) {
            try {
                JsonNode payload = json.readTree(n.getPayload());
                fromLevel = payload.path("from_level").asString(null);
                toLevel = payload.path("to_level").asString(null);
            } catch (RuntimeException e) {
                // payload hỏng: vẫn hiện thông báo, chỉ thiếu "từ" và "đến"
            }
        }
        return new NotificationResponse(n.getId(), n.getType(), who, n.getConversationId(), n.getResolvedAt() != null,
                n.getReadAt() != null, fromLevel, toLevel, n.getCreatedAt());
    }
}
