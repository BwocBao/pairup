package com.example.pairup.chat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Một dòng trong màn Đoạn chat - Figma 361:1763.
 *
 * <p>Gồm nhãn ngày, tin nhắn nhận/gửi, trạng thái "Đang nhập" và thẻ lịch hẹn. Tin nhắn chữ không phải tiếng Việt mang thêm
 * hàng "Dịch" dưới bong bóng: chạm để dịch sang tiếng Việt (dịch trên máy bằng ML Kit, xem {@link ChatTranslation}) và mở/ẩn bản dịch.</p>
 *
 * <p>Tin nhắn thật do {@link ChatViewModel} dựng từ dữ liệu server: {@link #key} ổn định để giữ vị trí cuộn, {@link #status} cho tin mình gửi.
 * Thẻ lịch hẹn được nhận ra từ nội dung tin (xem {@link ChatAppointment}) nên vẫn lưu và đồng bộ như tin chữ bình thường.</p>
 *
 * <p>Tin ảnh, tin đã sửa và tin đã thu hồi (docs/android-guide.md mục 6.4b): {@link #isImage}, {@link #imageUrl} (ảnh trên server) hoặc {@link #localImage}
 * (ảnh vừa chọn, hiện ngay trong lúc đang tải lên), {@link #edited} (hiện nhãn "đã chỉnh sửa"), {@link #deleted} (hiện "Tin nhắn đã được thu hồi" ở đúng chỗ đó).
 * {@link #serverId} là mã tin trên server (0 khi tin còn đang chờ); chỉ tin có mã mới sửa và thu hồi được.</p>
 */
public class ChatMessage {

    public enum Kind {
        DATE,
        INCOMING,
        OUTGOING,
        TYPING,
        APPOINTMENT
    }

    /** Trạng thái của tin MÌNH gửi. */
    public enum Status {
        /** Không hiện gì (đã gửi xong, hoặc là tin nhận). */
        NONE,
        SENDING,
        /** Gửi lỗi: chạm vào để gửi lại. */
        FAILED,
        /** Người kia đã đọc (chỉ hiện ở tin cuối cùng mình gửi mà người kia đã đọc). */
        SEEN
    }

    @NonNull
    public final Kind kind;

    @Nullable
    public final String text;

    /** true: tin có chữ, không phải tiếng Việt và ML Kit dịch được, nên hiện hàng "Dịch". */
    public final boolean canTranslate;

    /** Bản dịch tiếng Việt; null khi chưa dịch hoặc đang dịch. */
    @Nullable
    public final String translation;

    /** true: đang mở bản dịch, false: chỉ hiện nhãn "Dịch". */
    public final boolean translationExpanded;

    /** true: đang dịch (hiện "Đang dịch…"). */
    public final boolean translationLoading;

    /** true: lần dịch trước lỗi (hiện "Không dịch được, chạm để thử lại"). */
    public final boolean translationFailed;

    /** Khóa ổn định của dòng (mã tin trên server, hoặc clientMsgId khi tin chưa có mã); null với dòng không phải tin nhắn. */
    @Nullable
    public final String key;

    /** Mã tin do app đặt khi gửi; dùng để gửi lại tin lỗi. null với tin nhận. */
    @Nullable
    public final String clientMsgId;

    @NonNull
    public final Status status;

    /** true nếu đây là tin MÌNH gửi (quyết định bên phải và các nút quản lý lịch hẹn). */
    public final boolean mine;

    /** Mốc giờ hẹn (mili giây) của thẻ lịch hẹn; 0 với các loại dòng khác. */
    public final long appointmentAtMillis;

    /** Thẻ lịch hẹn đã bị hủy. */
    public final boolean appointmentCancelled;

    /** Mã tin trên server; 0 khi tin chưa được server xác nhận (đang gửi, gửi lỗi) hoặc không phải tin nhắn. */
    public final long serverId;

    /** Lúc tin được gửi (mili giây), để biết còn trong 15 phút cho phép sửa hay không; 0 nếu không có. */
    public final long createdAtMillis;

    /** Tin ảnh (type = IMAGE). */
    public final boolean isImage;

    /** Địa chỉ ảnh trên server (đã gửi xong); null nếu chưa có hoặc không phải tin ảnh. */
    @Nullable
    public final String imageUrl;

    /** Ảnh người dùng vừa chọn trên máy (Uri dạng chữ), hiện ngay khi tin còn đang tải lên; null khi tin đã có {@link #imageUrl}. */
    @Nullable
    public final String localImage;

    /** Tin đã được sửa: hiện nhãn "đã chỉnh sửa". */
    public final boolean edited;

    /** Tin đã bị thu hồi: hiện "Tin nhắn đã được thu hồi", không còn nội dung hay ảnh. */
    public final boolean deleted;

    private ChatMessage(@NonNull Kind kind,
                        @Nullable String text,
                        boolean canTranslate,
                        @Nullable String translation,
                        boolean translationExpanded,
                        boolean translationLoading,
                        boolean translationFailed,
                        @Nullable String key,
                        @Nullable String clientMsgId,
                        @NonNull Status status,
                        boolean mine,
                        long appointmentAtMillis,
                        boolean appointmentCancelled,
                        long serverId,
                        long createdAtMillis,
                        boolean isImage,
                        @Nullable String imageUrl,
                        @Nullable String localImage,
                        boolean edited,
                        boolean deleted) {
        this.kind = kind;
        this.text = text;
        this.canTranslate = canTranslate;
        this.translation = translation;
        this.translationExpanded = translationExpanded;
        this.translationLoading = translationLoading;
        this.translationFailed = translationFailed;
        this.key = key;
        this.clientMsgId = clientMsgId;
        this.status = status;
        this.mine = mine;
        this.appointmentAtMillis = appointmentAtMillis;
        this.appointmentCancelled = appointmentCancelled;
        this.serverId = serverId;
        this.createdAtMillis = createdAtMillis;
        this.isImage = isImage;
        this.imageUrl = imageUrl;
        this.localImage = localImage;
        this.edited = edited;
        this.deleted = deleted;
    }

    @NonNull
    public static ChatMessage date(@NonNull String label) {
        return new ChatMessage(Kind.DATE, label, false, null, false, false, false, "date:" + label, null, Status.NONE,
                false, 0, false, 0, 0, false, null, null, false, false);
    }

    @NonNull
    public static ChatMessage incoming(@NonNull String text,
                                       @Nullable String translation,
                                       boolean translationExpanded) {
        return new ChatMessage(Kind.INCOMING, text, translation != null, translation, translationExpanded, false, false,
                null, null, Status.NONE, false, 0, false, 0, 0, false, null, null, false, false);
    }

    @NonNull
    public static ChatMessage outgoing(@NonNull String text) {
        return new ChatMessage(Kind.OUTGOING, text, false, null, false, false, false, null, null, Status.NONE,
                true, 0, false, 0, 0, false, null, null, false, false);
    }

    /** Tin nhận từ người kia, có mã thật trên server. */
    @NonNull
    public static ChatMessage incomingReal(@NonNull String key, @NonNull String text) {
        return new ChatMessage(Kind.INCOMING, text, false, null, false, false, false, key, null, Status.NONE,
                false, 0, false, 0, 0, false, null, null, false, false);
    }

    /** Tin mình gửi (đã có mã thật hoặc còn đang chờ), kèm trạng thái. */
    @NonNull
    public static ChatMessage outgoingReal(@NonNull String key, @NonNull String text, @NonNull String clientMsgId, @NonNull Status status) {
        return new ChatMessage(Kind.OUTGOING, text, false, null, false, false, false, key, clientMsgId, status,
                true, 0, false, 0, 0, false, null, null, false, false);
    }

    /**
     * Một tin thật (chữ, ảnh hoặc đã thu hồi) do {@link ChatViewModel} dựng từ dữ liệu server hoặc từ tin đang chờ. {@code mine} quyết định bên phải hay trái.
     * {@code text} là nội dung chữ (rỗng với tin ảnh và tin đã thu hồi). Phần dịch do {@link ChatViewModel} giữ theo khóa tin và truyền vào đây.
     */
    @NonNull
    public static ChatMessage real(boolean mine,
                                   @NonNull String key,
                                   @NonNull String text,
                                   @Nullable String clientMsgId,
                                   @NonNull Status status,
                                   long serverId,
                                   long createdAtMillis,
                                   boolean isImage,
                                   @Nullable String imageUrl,
                                   @Nullable String localImage,
                                   boolean edited,
                                   boolean deleted,
                                   boolean canTranslate,
                                   @Nullable String translation,
                                   boolean translationExpanded,
                                   boolean translationLoading,
                                   boolean translationFailed) {
        return new ChatMessage(mine ? Kind.OUTGOING : Kind.INCOMING, text, canTranslate, translation,
                translationExpanded, translationLoading, translationFailed, key, clientMsgId, status,
                mine, 0, false, serverId, createdAtMillis, isImage, imageUrl, localImage, edited, deleted);
    }

    @NonNull
    public static ChatMessage typing(@NonNull String label) {
        return new ChatMessage(Kind.TYPING, label, false, null, false, false, false, "typing", null, Status.NONE,
                false, 0, false, 0, 0, false, null, null, false, false);
    }

    /** Thẻ lịch hẹn, dựng từ một tin chữ đã được {@link ChatAppointment} giải mã. */
    @NonNull
    public static ChatMessage appointment(@NonNull String key,
                                          @NonNull String clientMsgId,
                                          @NonNull Status status,
                                          boolean mine,
                                          long atMillis,
                                          boolean cancelled) {
        return new ChatMessage(Kind.APPOINTMENT, null, false, null, false, false, false, key, clientMsgId, status,
                mine, atMillis, cancelled, 0, 0, false, null, null, false, false);
    }
}
