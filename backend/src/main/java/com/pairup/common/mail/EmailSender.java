package com.pairup.common.mail;

/**
 * Gửi một email văn bản thuần. Tách thành interface để đổi cách gửi mà không sửa nơi dùng:
 * SmtpEmailSender gửi thật qua SMTP (Gmail), LoggingEmailSender chỉ in ra log (khi phát triển chưa có Gmail).
 * Cách nào được dùng do thuộc tính pairup.mail.mode quyết định (smtp hoặc log).
 */
public interface EmailSender {

    /** Gửi email. Ném RuntimeException nếu gửi thất bại (người gọi tự quyết định xử lý). */
    void send(String to, String subject, String body);
}
