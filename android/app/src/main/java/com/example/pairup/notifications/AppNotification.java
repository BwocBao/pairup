package com.example.pairup.notifications;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.List;

/**
 * Một thông báo trong tab Thông báo - Figma 321:1681.
 *
 * <p>Dựng từ {@code GET /api/notifications} (xem {@link NotificationsViewModel}): mỗi thông báo gồm người gây ra, nội dung theo loại, thời gian, avatar, badge
 * và các hành động tuỳ chọn. Bốn loại hiện có: FRIEND_REQUEST, FRIEND_ACCEPTED, FRIEND_DECLINED, MISSED_CALL.</p>
 */
public final class AppNotification {

    /** Badge nhỏ ở góc avatar; {@link #NONE} là không có badge. */
    public enum Badge {
        NONE,
        MESSAGE,
        MISSED_CALL
    }

    /** Mã thông báo trên server (dùng để đánh dấu đã đọc và để phân trang). */
    public final long id;

    /** FRIEND_REQUEST, FRIEND_ACCEPTED, FRIEND_DECLINED hoặc MISSED_CALL. */
    @NonNull
    public final String type;

    /** Mã người gây ra thông báo; 0 nếu họ đã xóa tài khoản. */
    public final long actorId;

    /** Cuộc trò chuyện liên quan (mở chat, chấp nhận kết bạn, mời luyện lại); null nếu không có. */
    @Nullable
    public final Long conversationId;

    /** Tiêu đề nhóm ("Hôm nay", "Hôm qua", "Cũ hơn"). */
    @StringRes
    public final int sectionTitleRes;

    /** Tên người gửi, được tô màu nhấn trong nội dung. */
    @NonNull
    public final String actor;

    /** Phần nội dung sau tên người gửi (có thể xuống dòng). */
    @NonNull
    public final String message;

    @NonNull
    public final String time;

    /** Ảnh đại diện của người gây ra (địa chỉ HTTPS); null nếu chưa có (hiện chữ cái đầu của tên). */
    @Nullable
    public final String avatarUrl;

    @NonNull
    public final Badge badge;

    /** Hành động tuỳ chọn dưới nội dung; null hoặc rỗng là không có nút. */
    @Nullable
    public final List<NotificationAction> actions;

    /** Thông báo chưa đọc có nền xanh và được giữ lại khi lọc "Chưa đọc". */
    public boolean unread;

    public AppNotification(long id,
                           @NonNull String type,
                           long actorId,
                           @Nullable Long conversationId,
                           @StringRes int sectionTitleRes,
                           @NonNull String actor,
                           @NonNull String message,
                           @NonNull String time,
                           @Nullable String avatarUrl,
                           @NonNull Badge badge,
                           @Nullable List<NotificationAction> actions,
                           boolean unread) {
        this.id = id;
        this.type = type;
        this.actorId = actorId;
        this.conversationId = conversationId;
        this.sectionTitleRes = sectionTitleRes;
        this.actor = actor;
        this.message = message;
        this.time = time;
        this.avatarUrl = avatarUrl;
        this.badge = badge;
        this.actions = actions;
        this.unread = unread;
    }
}
