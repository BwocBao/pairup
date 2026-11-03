package com.pairup.common.mail;

/**
 * Gửi email (chữ thuần hoặc HTML). Tách thành interface để đổi cách gửi mà không sửa nơi dùng:
 * SmtpEmailSender gửi thật qua SMTP (Gmail), LoggingEmailSender chỉ in ra log (khi phát triển chưa có Gmail).
 * Cách nào được dùng do thuộc tính pairup.mail.mode quyết định (smtp hoặc log).
 */
public interface EmailSender {

    /** Gửi email chữ thuần. Ném RuntimeException nếu gửi thất bại (người gọi tự quyết định xử lý). */
    void send(String to, String subject, String body);

    /**
     * Gửi email HTML kèm bản chữ thuần dự phòng (multipart/alternative: trình đọc email tự chọn bản hiện được). Mặc định chỉ gửi bản chữ thuần, để
     * các bộ gửi không có HTML (chỉ in log, bộ gửi giả trong test) vẫn đọc được nội dung; SmtpEmailSender ghi đè để gửi HTML thật, kèm logo.
     */
    default void sendHtml(String to, String subject, String html, String plainText) {
        send(to, subject, plainText);
    }
}
