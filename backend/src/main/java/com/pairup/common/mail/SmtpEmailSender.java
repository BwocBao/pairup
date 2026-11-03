package com.pairup.common.mail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Gửi email thật qua SMTP (mặc định Gmail, cấu hình ở spring.mail.* trong application.yaml).
 * Chỉ được tạo khi pairup.mail.mode = smtp (là giá trị mặc định).
 *
 * Với Gmail: địa chỉ người gửi (From) PHẢI trùng tài khoản đăng nhập SMTP, nên mặc định lấy từ MAIL_USERNAME.
 * Tài khoản dùng "mật khẩu ứng dụng" (App Password) do Google cấp, không dùng mật khẩu đăng nhập Gmail.
 */
@Component
@ConditionalOnProperty(prefix = "pairup.mail", name = "mode", havingValue = "smtp", matchIfMissing = true)
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpEmailSender(JavaMailSender mailSender, @Value("${pairup.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    /** Logo đính kèm vào thư và được HTML gọi bằng {@code cid:logo} (Gmail không hiện ảnh nhúng dạng data: và chặn SVG). */
    private static final ClassPathResource LOGO = new ClassPathResource("mail/logo.png");

    @Override
    public void sendHtml(String to, String subject, String html, String plainText) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            // true = nhiều phần: bản chữ thuần + bản HTML + ảnh logo đính kèm gắn vào HTML (multipart/related)
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(new InternetAddress(from, "PairUp", "UTF-8"));
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(plainText, html);    // (chữ thuần, HTML)
            helper.addInline("logo", LOGO, "image/png");
            mailSender.send(message);
        } catch (Exception e) {
            throw new IllegalStateException("Gửi email thất bại", e);
        }
    }

    @Override
    public void send(String to, String subject, String body) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            // UTF-8 để tiếng Việt có dấu hiển thị đúng ở cả tiêu đề lẫn nội dung
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(new InternetAddress(from, "PairUp", "UTF-8"));
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(body, false);        // false = văn bản thuần, không phải HTML
            mailSender.send(message);
        } catch (Exception e) {
            throw new IllegalStateException("Gửi email thất bại", e);
        }
    }
}
