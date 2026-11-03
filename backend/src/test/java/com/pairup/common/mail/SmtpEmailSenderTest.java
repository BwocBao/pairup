package com.pairup.common.mail;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * Cấu trúc thư thật mà SmtpEmailSender dựng cho email HTML (không gửi đi đâu: bộ gửi giả chỉ giữ lại MimeMessage):
 * bản chữ thuần + bản HTML + logo đính kèm gắn vào HTML bằng Content-ID "logo".
 */
class SmtpEmailSenderTest {

    private MimeMessage sent;

    private SmtpEmailSender sender() {
        JavaMailSenderImpl mail = new JavaMailSenderImpl() {
            @Override
            public void send(MimeMessage message) {
                sent = message;
            }
        };
        return new SmtpEmailSender(mail, "no-reply@pairup.test");
    }

    /** Mọi phần lá của thư (đi xuống qua các multipart lồng nhau). */
    private static List<BodyPart> leaves(Multipart multipart) throws Exception {
        List<BodyPart> out = new ArrayList<>();
        for (int i = 0; i < multipart.getCount(); i++) {
            BodyPart part = multipart.getBodyPart(i);
            if (part.getContent() instanceof Multipart nested) {
                out.addAll(leaves(nested));
            } else {
                out.add(part);
            }
        }
        return out;
    }

    @Test
    @DisplayName("Email HTML: có bản chữ thuần, bản HTML (UTF-8, tiếng Việt đúng dấu) và ảnh logo PNG đính kèm với Content-ID <logo>")
    void htmlMailHasTextHtmlAndInlineLogo() throws Exception {
        sender().sendHtml("b@x.com", "Mã xác nhận email PairUp", "<html><body><img src=\"cid:logo\"><p>Xin chào Việt Nam</p></body></html>",
                "Xin chào, mã của bạn là 123456");

        sent.saveChanges();
        assertThat(sent.getSubject()).isEqualTo("Mã xác nhận email PairUp");
        assertThat(sent.getFrom()[0].toString()).contains("PairUp").contains("no-reply@pairup.test");
        List<BodyPart> parts = leaves((Multipart) sent.getContent());

        BodyPart text = parts.stream().filter(p -> isType(p, "text/plain")).findFirst().orElseThrow();
        BodyPart html = parts.stream().filter(p -> isType(p, "text/html")).findFirst().orElseThrow();
        BodyPart logo = parts.stream().filter(p -> isType(p, "image/png")).findFirst().orElseThrow();
        assertThat(text.getContent()).isEqualTo("Xin chào, mã của bạn là 123456");
        assertThat((String) html.getContent()).contains("Xin chào Việt Nam").contains("cid:logo");
        assertThat(logo.getHeader("Content-ID")).containsExactly("<logo>");
        assertThat(logo.getDisposition()).isEqualTo(Part.INLINE);
        assertThat(logo.getInputStream().readNBytes(8)).as("đúng là tệp PNG").containsExactly(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
    }

    @Test
    @DisplayName("Email chữ thuần (send) vẫn là một phần text/plain, không có HTML hay ảnh")
    void plainMailStaysPlain() throws Exception {
        sender().send("b@x.com", "Chủ đề", "Nội dung thuần");

        sent.saveChanges();
        assertThat(sent.getContentType()).startsWith("text/plain");
        assertThat(sent.getContent()).isEqualTo("Nội dung thuần");
    }

    private static boolean isType(BodyPart part, String type) {
        try {
            return part.isMimeType(type);
        } catch (Exception e) {
            return false;
        }
    }
}
