package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.auth.entity.EmailCode.Purpose;
import com.pairup.auth.service.CodeIssuedEvent;
import com.pairup.auth.service.CodeMailRenderer;
import com.pairup.support.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Nội dung email gửi mã: dựng từ mẫu Thymeleaf (templates/mail/code.html) thành HTML có logo, và bản chữ thuần dự phòng.
 */
class CodeMailRendererTest extends IntegrationTest {

    @Autowired private CodeMailRenderer renderer;

    private CodeMailRenderer.Rendered render(Purpose purpose, String code) {
        return renderer.render(new CodeIssuedEvent("a@x.com", code, purpose, Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("Xác nhận email: HTML có logo (cid:logo), mỗi chữ số một ô, số phút hiệu lực và cảnh báo; bản chữ thuần có mã")
    void verifyEmailMail() {
        var mail = render(Purpose.VERIFY_EMAIL, "482913");

        assertThat(mail.subject()).isEqualTo("Mã xác nhận email PairUp");
        assertThat(mail.html())
                .contains("cid:logo")
                .contains("Xác nhận email của bạn")
                .contains("10 phút")
                .contains("Không chia sẻ mã này với bất kỳ ai");
        for (String digit : "482913".split("")) {
            assertThat(mail.html()).contains(">" + digit + "</div>");      // mỗi chữ số nằm trong một ô riêng
        }
        assertThat(mail.text()).contains("482913").contains("10 phút").doesNotContain("<");
    }

    @Test
    @DisplayName("Quên mật khẩu: tiêu đề và câu dẫn riêng cho đặt lại mật khẩu")
    void passwordResetMail() {
        var mail = render(Purpose.RESET_PASSWORD, "000123");

        assertThat(mail.subject()).isEqualTo("Mã đặt lại mật khẩu PairUp");
        assertThat(mail.html()).contains("Đặt lại mật khẩu").contains("Mã đặt lại mật khẩu của bạn là:");
        assertThat(mail.text()).contains("000123");
    }

    @Test
    @DisplayName("Mã KHÔNG nằm trong dòng xem trước (hiện ra ở thông báo màn hình khóa), chỉ nằm trong thân thư")
    void codeIsNotInPreheader() {
        var mail = render(Purpose.VERIFY_EMAIL, "735190");

        String preheader = mail.html().substring(mail.html().indexOf("display:none"), mail.html().indexOf("</div>", mail.html().indexOf("display:none")));
        assertThat(preheader).doesNotContain("735190");
    }

    @Test
    @DisplayName("Nội dung từ bên ngoài được thoát ký tự (th:text): mã chứa thẻ HTML không chèn được vào email")
    void htmlInCodeIsEscaped() {
        var mail = render(Purpose.VERIFY_EMAIL, "<b>1</b>");

        assertThat(mail.html()).doesNotContain("<b>1</b>").contains("&lt;");
    }
}
