package com.example.pairup.chat;

/**
 * Quy tắc "tin nào được sửa, được thu hồi" để app ẩn nút không dùng được (server vẫn là nơi quyết định cuối cùng và trả lỗi nếu app đoán sai).
 * Khớp với backend (docs/android-guide.md mục 6.4b):
 * <ul>
 *   <li><b>Sửa:</b> chỉ tin CHỮ của CHÍNH MÌNH, đã có mã trên server, chưa thu hồi, trong {@link #EDIT_WINDOW_MS} sau khi gửi. Thẻ lịch hẹn (tin chữ mang nội dung
 *       mã hóa, xem {@link ChatAppointment}) không sửa bằng chữ được: sửa sẽ làm hỏng thẻ, nên dùng nút "Thay đổi" của thẻ.</li>
 *   <li><b>Thu hồi:</b> tin của chính mình (chữ hoặc ảnh), đã có mã, chưa thu hồi, bất kỳ lúc nào.</li>
 * </ul>
 */
final class MessageRules {

    /** 15 phút, như server (EDIT_WINDOW_PASSED nếu quá). */
    static final long EDIT_WINDOW_MS = 15 * 60 * 1000L;

    /** Chừa vài giây cho lệch đồng hồ giữa máy và server: tin sát giờ chót không hiện nút Sửa, để người dùng khỏi bấm xong mới gặp lỗi. */
    private static final long SAFETY_MS = 10_000L;

    private MessageRules() {
    }

    /** Có hiện nút "Sửa" cho tin này không. */
    static boolean canEdit(boolean mine, boolean image, boolean deleted, long serverId, boolean appointment, long createdAtMillis, long nowMillis) {
        if (!mine || image || deleted || serverId <= 0 || appointment || createdAtMillis <= 0) {
            return false;
        }
        return nowMillis - createdAtMillis < EDIT_WINDOW_MS - SAFETY_MS;
    }

    /** Có hiện nút "Thu hồi" cho tin này không. */
    static boolean canDelete(boolean mine, boolean deleted, long serverId) {
        return mine && !deleted && serverId > 0;
    }

    /** Câu xem trước ở danh sách cuộc trò chuyện cho tin cuối: tin đã thu hồi và tin ảnh không có chữ nên dùng câu thay thế (null = dùng chữ của tin). */
    static String previewKind(boolean deleted, String type) {
        if (deleted) {
            return "DELETED";
        }
        if ("IMAGE".equals(type)) {
            return "IMAGE";
        }
        return null;
    }
}
