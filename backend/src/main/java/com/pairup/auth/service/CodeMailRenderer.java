package com.pairup.auth.service;

import com.pairup.auth.entity.EmailCode.Purpose;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Dựng nội dung email gửi mã 6 số (xác nhận email, quên mật khẩu): bản HTML từ mẫu Thymeleaf {@code templates/mail/code.html}
 * (có logo, ô số, cảnh báo bảo mật) và bản CHỮ THUẦN dự phòng cho trình đọc email không hiện được HTML.
 * Hai bản cùng một nội dung; thư gửi đi là multipart/alternative nên trình đọc tự chọn bản phù hợp.
 */
@Component
public class CodeMailRenderer {

    /** Một email đã dựng xong: tiêu đề, bản HTML và bản chữ thuần. */
    public record Rendered(String subject, String html, String text) {
    }

    private final TemplateEngine templates;

    public CodeMailRenderer(TemplateEngine templates) {
        this.templates = templates;
    }

    /**
     * Dựng email chứa mã 6 số: chọn tiêu đề và câu dẫn theo mục đích (xác nhận email hoặc đặt lại mật khẩu), rồi tạo HAI bản nội dung: HTML từ mẫu
     * Thymeleaf {@code mail/code} (mỗi chữ số một ô) và bản chữ thuần cho ứng dụng thư không hiện HTML. Số phút hiệu lực lấy đúng từ hạn của mã (tối thiểu 1).
     */
    public Rendered render(CodeIssuedEvent e) {
        long minutes = Math.max(1, e.validFor().toMinutes());
        String subject;
        String heading;
        String intro;
        if (e.purpose() == Purpose.VERIFY_EMAIL) {
            subject = "Mã xác nhận email PairUp";
            heading = "Xác nhận email của bạn";
            intro = "Mã xác nhận email của bạn là:";
        } else {
            subject = "Mã đặt lại mật khẩu PairUp";
            heading = "Đặt lại mật khẩu";
            intro = "Mã đặt lại mật khẩu của bạn là:";
        }

        Context context = new Context(new Locale("vi", "VN"));
        context.setVariable("heading", heading);
        context.setVariable("intro", intro);
        context.setVariable("digits", digitsOf(e.code()));
        context.setVariable("minutes", minutes);
        String html = templates.process("mail/code", context);

        String text = "Xin chào,\n\n" + intro + " " + e.code() + "\n\n"
                + "Mã có hiệu lực trong " + minutes + " phút. Không chia sẻ mã này với bất kỳ ai.\n\n"
                + "Nếu bạn không yêu cầu, hãy bỏ qua email này.\n\nPairUp";
        return new Rendered(subject, html, text);
    }

    /** "482913" thành ["4","8","2","9","1","3"]: mỗi chữ số một ô trong mẫu. */
    private static List<String> digitsOf(String code) {
        return code.chars().mapToObj(c -> String.valueOf((char) c)).toList();
    }
}
