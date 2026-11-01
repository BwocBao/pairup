package com.example.pairup.push;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.time.Instant;
import java.util.Map;

/**
 * Một tin FCM (tin DỮ LIỆU: server không gửi sẵn phần hiển thị, app tự dựng thông báo) đã được đọc ra.
 *
 * <p>Năm loại, theo trường {@code type}: {@code MESSAGE}, {@code FRIEND_REQUEST}, {@code FRIEND_ACCEPTED}, {@code CALL_INVITE},
 * {@code CALL_CANCEL}. Mọi giá trị server gửi đều là chuỗi; thiếu hoặc hỏng thì dùng giá trị mặc định chứ không ném lỗi, vì một tin
 * lỗi không được làm sập dịch vụ nhận tin. Loại lạ (server thêm loại mới mà app cũ chưa biết) thì {@link #parse} trả null để bỏ qua.</p>
 *
 * <p>Người liên quan nằm ở các trường khác nhau tùy loại: tin nhắn dùng {@code sender*}, kết bạn dùng {@code user*}, cuộc gọi dùng
 * {@code caller*}; {@link #peerId()}, {@link #peerName()} và {@link #peerAvatar()} gom lại cho gọn.</p>
 */
public final class PushMessage {

    public static final String MESSAGE = "MESSAGE";
    public static final String FRIEND_REQUEST = "FRIEND_REQUEST";
    public static final String FRIEND_ACCEPTED = "FRIEND_ACCEPTED";
    public static final String CALL_INVITE = "CALL_INVITE";
    public static final String CALL_CANCEL = "CALL_CANCEL";

    private final String type;
    private final Map<String, String> data;

    private PushMessage(String type, Map<String, String> data) {
        this.type = type;
        this.data = data;
    }

    /** Đọc tin; null nếu không có {@code type} hoặc là loại app chưa biết. */
    @Nullable
    public static PushMessage parse(@Nullable Map<String, String> data) {
        if (data == null) {
            return null;
        }
        String type = data.get("type");
        if (type == null) {
            return null;
        }
        switch (type) {
            case MESSAGE:
            case FRIEND_REQUEST:
            case FRIEND_ACCEPTED:
            case CALL_INVITE:
            case CALL_CANCEL:
                return new PushMessage(type, data);
            default:
                return null;
        }
    }

    @NonNull
    public String type() {
        return type;
    }

    /** Cuộc trò chuyện liên quan; 0 nếu tin không có. */
    public long conversationId() {
        return number("conversationId");
    }

    /** Mã cuộc gọi (UUID) của {@code CALL_INVITE} và {@code CALL_CANCEL}; rỗng nếu thiếu. */
    @NonNull
    public String callId() {
        return text("callId");
    }

    public long peerId() {
        return number(prefix() + "Id");
    }

    /** Tên người liên quan; rỗng nếu server không gửi (nơi hiển thị tự thay bằng "Người dùng"). */
    @NonNull
    public String peerName() {
        return text(prefix() + "Name");
    }

    /** Ảnh đại diện của người liên quan; null nếu chưa có ảnh. */
    @Nullable
    public String peerAvatar() {
        String avatar = text(prefix() + "Avatar");
        return avatar.isEmpty() ? null : avatar;
    }

    /** Đoạn đầu của tin nhắn (tối đa 100 ký tự); chỉ có ở {@code MESSAGE}. */
    @NonNull
    public String preview() {
        return text("preview");
    }

    /** Số tin chưa đọc của cuộc trò chuyện (chỉ {@code MESSAGE}); tối thiểu 1 vì tin vừa tới cũng là chưa đọc. */
    public int unreadCount() {
        return (int) Math.max(1, Math.min(number("unreadCount"), Integer.MAX_VALUE));
    }

    /** Lúc cuộc gọi hết đổ chuông (mili giây); 0 nếu không có hoặc đọc không được. */
    public long expiresAtMillis() {
        String value = text("expiresAt");
        if (value.isEmpty()) {
            return 0;
        }
        try {
            return Instant.parse(value).toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private String prefix() {
        switch (type) {
            case MESSAGE:
                return "sender";
            case CALL_INVITE:
            case CALL_CANCEL:
                return "caller";
            default:
                return "user";
        }
    }

    @NonNull
    private String text(String key) {
        String value = data.get(key);
        return value == null ? "" : value;
    }

    private long number(String key) {
        try {
            return Long.parseLong(text(key));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
