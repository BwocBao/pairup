package com.pairup.feedback;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Góp ý và báo lỗi: POST /api/feedback. */
class FeedbackTest extends IntegrationTest {

    private Api.Resp send(Account a, String body) {
        return api.post("/api/feedback", body, a.accessToken());
    }

    private int rows() {
        return jdbc.queryForObject("select count(*) from app_feedback", Integer.class);
    }

    @Test
    @DisplayName("Báo lỗi: 201 kèm mã, ghi đúng loại, khu vực, người gửi; nội dung bị cắt khoảng trắng hai đầu")
    void bugReportIsStored() {
        var a = newVerifiedAccount();

        var r = send(a, Json.of("type", "BUG", "areas", List.of("CALL", "NOTIFICATION"), "content", "  Cuoc goi bi mat tieng  "));

        assertThat(r.status()).isEqualTo(201);
        long id = r.<Number>at("$.id").longValue();
        var row = jdbc.queryForMap("select user_id, type, array_to_string(areas, ',') as areas, rating, content, screenshot_url from app_feedback where id = ?", id);
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(row.get("type")).isEqualTo("BUG");
        assertThat(row.get("areas")).isEqualTo("CALL,NOTIFICATION");
        assertThat(row.get("rating")).isNull();
        assertThat(row.get("content")).isEqualTo("Cuoc goi bi mat tieng");
        assertThat(row.get("screenshot_url")).isNull();
    }

    @Test
    @DisplayName("Góp ý kèm số sao, không chọn khu vực: ghi rating và danh sách khu vực rỗng")
    void suggestionWithRating() {
        var a = newVerifiedAccount();

        var r = send(a, Json.of("type", "SUGGESTION", "rating", 4, "content", "Rat thich ung dung"));

        assertThat(r.status()).isEqualTo(201);
        var row = jdbc.queryForMap("select type, rating, array_length(areas, 1) as n from app_feedback where id = ?", r.<Number>at("$.id").longValue());
        assertThat(row.get("type")).isEqualTo("SUGGESTION");
        assertThat(((Number) row.get("rating")).intValue()).isEqualTo(4);
        assertThat(row.get("n")).as("mảng rỗng").isNull();
    }

    @Test
    @DisplayName("Nội dung đúng 2000 ký tự được nhận")
    void maxContentAccepted() {
        var a = newVerifiedAccount();

        assertThat(send(a, Json.of("type", "SUGGESTION", "content", "x".repeat(2000))).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Dữ liệu sai thì 400 VALIDATION_ERROR và không ghi gì: thiếu hoặc sai type, khu vực lạ hoặc trùng, sao ngoài 1 đến 5, nội dung rỗng hoặc quá 2000")
    void invalidRequests() {
        var a = newVerifiedAccount();
        String[] bad = {
                Json.of("content", "Thieu type"),
                Json.of("type", "COMPLAINT", "content", "Sai type"),
                Json.of("type", "BUG", "areas", List.of("PAYMENT"), "content", "Khu vuc la"),
                Json.of("type", "BUG", "areas", List.of("CALL", "CALL"), "content", "Khu vuc trung"),
                Json.of("type", "SUGGESTION", "rating", 0, "content", "Sao thap"),
                Json.of("type", "SUGGESTION", "rating", 6, "content", "Sao cao"),
                Json.of("type", "BUG"),
                Json.of("type", "BUG", "content", "   "),
                Json.of("type", "BUG", "content", "x".repeat(2001)),
        };
        for (String body : bad) {
            var r = send(a, body);
            assertThat(r.status()).as(body.length() > 120 ? "nội dung dài" : body).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(rows()).isZero();
    }

    @Test
    @DisplayName("Mỗi người tối đa 5 lần mỗi giờ: lần thứ sáu bị 429, người khác không bị ảnh hưởng")
    void rateLimited() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        for (int i = 0; i < 5; i++) {
            assertThat(send(a, Json.of("type", "SUGGESTION", "content", "Gop y so " + i)).status()).isEqualTo(201);
        }

        var sixth = send(a, Json.of("type", "SUGGESTION", "content", "Gop y thu sau"));

        assertThat(sixth.status()).isEqualTo(429);
        assertThat(sixth.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(rows()).isEqualTo(5);
        assertThat(send(b, Json.of("type", "SUGGESTION", "content", "Nguoi khac")).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Chưa đăng nhập thì 401 và không ghi gì")
    void requiresLogin() {
        var r = api.post("/api/feedback", Json.of("type", "BUG", "content", "Khong dang nhap"));

        assertThat(r.status()).isEqualTo(401);
        assertThat(rows()).isZero();
    }

    // ------------------------------------------------------------------ ảnh chụp màn hình

    private long feedbackOf(Account a) {
        var r = send(a, Json.of("type", "BUG", "content", "Cuoc goi bi mat tieng"));
        assertThat(r.status()).isEqualTo(201);
        return r.<Number>at("$.id").longValue();
    }

    private Api.Resp shot(Account a, long feedbackId, byte[] content, String fileName, String contentType) {
        return api.postMultipart("/api/feedback/" + feedbackId + "/screenshot", "file", fileName, contentType, content, a.accessToken());
    }

    private static byte[] image(int w, int h, String format) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, w, h);
        g.dispose();
        var out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private String screenshotUrl(long feedbackId) {
        return jdbc.queryForObject("select screenshot_url from app_feedback where id = ?", String.class, feedbackId);
    }

    @Test
    @DisplayName("Đính kèm ảnh: ảnh cao 1200x2400 được thu về 800x1600 (giữ tỉ lệ, KHÔNG cắt vuông), lưu JPEG dưới tên theo mã góp ý, URL ghi vào góp ý và trả về")
    void screenshotIsScaledKeepingAspect() throws Exception {
        var a = newVerifiedAccount();
        long id = feedbackOf(a);

        var r = shot(a, id, image(1200, 2400, "png"), "man-hinh.png", "image/png");

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<Number>at("$.id").longValue()).isEqualTo(id);
        String url = r.at("$.screenshotUrl");
        assertThat(url).startsWith("https://img.test/").contains("feedback/" + id);
        assertThat(screenshotUrl(id)).isEqualTo(url);
        assertThat(images.uploads()).containsExactly("feedback/" + id);
        byte[] stored = images.get("feedback/" + id);
        assertThat(stored[0] & 0xFF).as("JPEG bắt đầu bằng FF D8").isEqualTo(0xFF);
        assertThat(stored[1] & 0xFF).isEqualTo(0xD8);
        BufferedImage out = ImageIO.read(new ByteArrayInputStream(stored));
        assertThat(out.getWidth()).isEqualTo(800);
        assertThat(out.getHeight()).isEqualTo(1600);
    }

    @Test
    @DisplayName("Đính kèm ảnh: ảnh nhỏ hơn 1600 giữ nguyên kích thước và tỉ lệ (không phóng to, không cắt vuông); ảnh ngang cũng thu theo cạnh dài")
    void smallScreenshotKeepsSize() throws Exception {
        var a = newVerifiedAccount();
        long small = feedbackOf(a);
        assertThat(shot(a, small, image(300, 500, "jpg"), "nho.jpg", "image/jpeg").status()).isEqualTo(200);
        BufferedImage s = ImageIO.read(new ByteArrayInputStream(images.get("feedback/" + small)));
        assertThat(s.getWidth()).isEqualTo(300);
        assertThat(s.getHeight()).isEqualTo(500);

        // gửi ảnh ngang 2400x1200 cho một góp ý khác (người này đã gửi 1 góp ý, còn lượt)
        long wide = feedbackOf(a);
        assertThat(shot(a, wide, image(2400, 1200, "png"), "ngang.png", "image/png").status()).isEqualTo(200);
        BufferedImage w = ImageIO.read(new ByteArrayInputStream(images.get("feedback/" + wide)));
        assertThat(w.getWidth()).isEqualTo(1600);
        assertThat(w.getHeight()).isEqualTo(800);
    }

    @Test
    @DisplayName("Đính kèm lại cho cùng một góp ý là THAY ảnh: vẫn một ảnh trong kho, URL mới ghi vào góp ý")
    void screenshotIsReplaced() throws Exception {
        var a = newVerifiedAccount();
        long id = feedbackOf(a);
        String first = shot(a, id, image(400, 800, "png"), "1.png", "image/png").at("$.screenshotUrl");

        String second = shot(a, id, image(500, 900, "png"), "2.png", "image/png").at("$.screenshotUrl");

        assertThat(second).isNotEqualTo(first);
        assertThat(screenshotUrl(id)).isEqualTo(second);
        assertThat(images.storedCount()).isEqualTo(1);
        assertThat(images.uploads()).containsExactly("feedback/" + id, "feedback/" + id);
    }

    @Test
    @DisplayName("Chỉ chủ góp ý mới đính kèm được: góp ý của người khác hoặc không tồn tại đều 404, chưa đăng nhập 401; không lưu ảnh nào")
    void onlyOwnerCanAttach() throws Exception {
        var owner = newVerifiedAccount();
        var other = newVerifiedAccount();
        long id = feedbackOf(owner);

        var byOther = shot(other, id, image(300, 500, "png"), "a.png", "image/png");
        var missing = shot(owner, 999_999, image(300, 500, "png"), "a.png", "image/png");
        var anonymous = api.postMultipart("/api/feedback/" + id + "/screenshot", "file", "a.png", "image/png", image(300, 500, "png"), null);

        assertThat(byOther.status()).isEqualTo(404);
        assertThat(byOther.code()).isEqualTo("NOT_FOUND");
        assertThat(missing.status()).isEqualTo(404);
        assertThat(anonymous.status()).isEqualTo(401);
        assertThat(images.uploads()).isEmpty();
        assertThat(screenshotUrl(id)).isNull();
    }

    @Test
    @DisplayName("Tệp không phải ảnh (văn bản, GIF, ảnh hỏng) thì 400 INVALID_IMAGE, góp ý không có ảnh, kho ảnh không bị gọi; thiếu phần file thì 400")
    void invalidImagesAreRejected() throws Exception {
        var a = newVerifiedAccount();
        long id = feedbackOf(a);

        var text = shot(a, id, "day khong phai anh".getBytes(), "x.png", "image/png");
        var gif = shot(a, id, image(300, 500, "gif"), "x.gif", "image/gif");
        byte[] truncated = image(400, 800, "png");
        var broken = shot(a, id, java.util.Arrays.copyOf(truncated, truncated.length / 2), "x.png", "image/png");
        var tiny = shot(a, id, image(20, 20, "png"), "x.png", "image/png");
        var noPart = api.postMultipart("/api/feedback/" + id + "/screenshot", "anh", "a.png", "image/png", image(300, 500, "png"), a.accessToken());

        for (var r : java.util.List.of(text, gif, broken, tiny, noPart)) {
            assertThat(r.status()).as(r.body()).isEqualTo(400);
        }
        assertThat(text.code()).isEqualTo("INVALID_IMAGE");
        assertThat(gif.code()).isEqualTo("INVALID_IMAGE");
        assertThat(broken.code()).isEqualTo("INVALID_IMAGE");
        assertThat(tiny.code()).isEqualTo("INVALID_IMAGE");
        assertThat(images.uploads()).isEmpty();
        assertThat(screenshotUrl(id)).isNull();
    }

    @Test
    @DisplayName("Tệp quá 2 MB thì 413 PAYLOAD_TOO_LARGE")
    void tooLarge() {
        var a = newVerifiedAccount();
        long id = feedbackOf(a);
        byte[] big = new byte[2_300_000];
        new java.util.Random(5).nextBytes(big);

        var r = shot(a, id, big, "to.png", "image/png");

        assertThat(r.status()).isEqualTo(413);
        assertThat(r.code()).isEqualTo("PAYLOAD_TOO_LARGE");
        assertThat(images.uploads()).isEmpty();
    }

    @Test
    @DisplayName("Kho ảnh lỗi thì 502 SCREENSHOT_UPLOAD_FAILED, góp ý còn nguyên và ảnh cũ (nếu có) không mất; kho ảnh chạy lại thì thử lại được")
    void storageFailureKeepsFeedback() throws Exception {
        var a = newVerifiedAccount();
        long id = feedbackOf(a);
        String old = shot(a, id, image(400, 800, "png"), "1.png", "image/png").at("$.screenshotUrl");

        images.setFailing(true);
        var failed = shot(a, id, image(500, 900, "png"), "2.png", "image/png");

        assertThat(failed.status()).isEqualTo(502);
        assertThat(failed.code()).isEqualTo("SCREENSHOT_UPLOAD_FAILED");
        assertThat(rows()).isEqualTo(1);
        assertThat(screenshotUrl(id)).as("ảnh cũ còn nguyên").isEqualTo(old);

        images.setFailing(false);
        assertThat(shot(a, id, image(500, 900, "png"), "2.png", "image/png").status()).isEqualTo(200);
        assertThat(screenshotUrl(id)).isNotEqualTo(old);
    }

    @Test
    @DisplayName("Mỗi người tối đa 10 ảnh mỗi giờ: ảnh thứ 11 bị 429, người khác không bị ảnh hưởng")
    void screenshotRateLimited() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long id = feedbackOf(a);
        long idB = feedbackOf(b);
        byte[] png = image(300, 500, "png");
        for (int i = 0; i < 10; i++) {
            assertThat(shot(a, id, png, "a.png", "image/png").status()).as("ảnh thứ " + (i + 1)).isEqualTo(200);
        }

        var eleventh = shot(a, id, png, "a.png", "image/png");

        assertThat(eleventh.status()).isEqualTo(429);
        assertThat(eleventh.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(shot(b, idB, png, "b.png", "image/png").status()).isEqualTo(200);
    }
}
