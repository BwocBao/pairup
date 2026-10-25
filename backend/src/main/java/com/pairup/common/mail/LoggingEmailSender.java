package com.pairup.common.mail;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * KHÔNG gửi email, chỉ in toàn bộ nội dung (kèm mã 6 số) ra log. Dùng khi phát triển trên máy chưa có Gmail:
 * đặt biến môi trường MAIL_MODE=log rồi đọc mã trong cửa sổ Run của IntelliJ.
 *
 * NGUY HIỂM nếu dùng khi chạy thật: ai đọc được log là lấy được mã xác nhận của người khác. Vì vậy chỉ bật khi
 * pairup.mail.mode = log (không bao giờ là mặc định) và in cảnh báo lớn lúc khởi động.
 */
@Component
@ConditionalOnProperty(prefix = "pairup.mail", name = "mode", havingValue = "log")
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @PostConstruct
    void warn() {
        log.warn("=== MAIL_MODE=log: email KHÔNG được gửi, mã xác nhận sẽ in ra log. CHỈ DÙNG KHI PHÁT TRIỂN ===");
    }

    @Override
    public void send(String to, String subject, String body) {
        // Đưa về một dòng để dễ đọc và dễ tìm bằng grep
        log.info("[MAIL-LOG] to={} subject=\"{}\" body=\"{}\"", to, subject, body.replace("\n", " | "));
    }
}
