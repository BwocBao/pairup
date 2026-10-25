package com.pairup.auth.service;

import com.pairup.auth.entity.EmailCode.Purpose;
import com.pairup.common.mail.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Gửi email chứa mã khi nhận CodeIssuedEvent. Hai điểm quan trọng:
 *
 * 1. AFTER_COMMIT: chỉ gửi SAU KHI giao dịch đã lưu mã vào CSDL thành công. Nếu gửi trước mà giao dịch sau đó hủy
 *    (hoặc chưa kịp lưu), người dùng nhận mã không tồn tại hoặc nhập mã mà server chưa thấy. fallbackExecution = true
 *    để vẫn gửi nếu có ai phát sự kiện ngoài giao dịch.
 * 2. @Async("mailExecutor"): gửi ở luồng riêng. API không phải chờ SMTP (có thể mất vài giây), và SMTP chết cũng
 *    không làm đăng ký hay quên mật khẩu bị lỗi: người dùng chỉ không nhận được email và bấm "gửi lại mã".
 *
 * Khi gửi lỗi ta chỉ ghi log (có che địa chỉ email, KHÔNG ghi mã).
 */
@Component
public class CodeMailListener {

    private static final Logger log = LoggerFactory.getLogger(CodeMailListener.class);

    private final EmailSender sender;

    public CodeMailListener(EmailSender sender) {
        this.sender = sender;
    }

    @Async("mailExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCodeIssued(CodeIssuedEvent e) {
        long minutes = Math.max(1, e.validFor().toMinutes());
        String subject;
        String intro;
        if (e.purpose() == Purpose.VERIFY_EMAIL) {
            subject = "Mã xác nhận email PairUp";
            intro = "Mã xác nhận email của bạn là:";
        } else {
            subject = "Mã đặt lại mật khẩu PairUp";
            intro = "Mã đặt lại mật khẩu của bạn là:";
        }
        String body = "Xin chào,\n\n" + intro + " " + e.code() + "\n\n"
                + "Mã có hiệu lực trong " + minutes + " phút. Không chia sẻ mã này với bất kỳ ai.\n\n"
                + "Nếu bạn không yêu cầu, hãy bỏ qua email này.\n\nPairUp";
        try {
            sender.send(e.email(), subject, body);
        } catch (Exception ex) {
            log.error("Gửi email {} tới {} thất bại", e.purpose(), mask(e.email()), ex);
        }
    }

    /** "nguyenvan@gmail.com" thành "ng***@gmail.com": đủ để điều tra lỗi mà không lộ cả địa chỉ trong log. */
    static String mask(String email) {
        int at = email.indexOf('@');
        if (at < 2) {
            return "***" + email.substring(Math.max(at, 0));
        }
        return email.substring(0, 2) + "***" + email.substring(at);
    }
}
