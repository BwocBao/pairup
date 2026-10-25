package com.pairup.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * POST / DELETE /api/users/me/avatar: tải và xóa ảnh đại diện. Kho ảnh là bản giả trong bộ nhớ (CapturingImageStorage),
 * còn việc nói chuyện thật với Cloudinary được kiểm tra riêng ở CloudinaryImageStorageTest.
 */
class AvatarTest extends IntegrationTest {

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

    private Api.Resp upload(String token, byte[] content, String fileName, String contentType) {
        return api.postMultipart("/api/users/me/avatar", "file", fileName, contentType, content, token);
    }

    private Api.Resp uploadJpeg(String token) throws IOException {
        return upload(token, image(800, 600, "jpg"), "avatar.jpg", "image/jpeg");
    }

    private String avatarOf(String token) {
        return me(token).at("$.avatarUrl");
    }

    @Test
    @DisplayName("Chưa có ảnh: avatarUrl là null")
    void noAvatarByDefault() {
        var acc = newVerifiedAccount();

        var r = me(acc.accessToken());

        assertThat(r.has("$.avatarUrl")).isTrue();
        assertThat(r.<String>at("$.avatarUrl")).isNull();
    }

    @Test
    @DisplayName("Tải ảnh JPEG: 200, avatarUrl là URL ảnh trên kho, ảnh lưu là JPEG 512x512 dưới tên theo id, hồ sơ và CSDL khớp")
    void uploadSucceeds() throws IOException {
        var acc = newVerifiedAccount();

        var r = uploadJpeg(acc.accessToken());

        assertThat(r.status()).isEqualTo(200);
        String url = r.at("$.avatarUrl");
        long id = userId(acc.email());
        assertThat(url).startsWith("https://").endsWith("avatars/" + id + ".jpg");
        assertThat(r.<String>at("$.email")).isEqualTo(acc.email());
        assertThat(images.uploads()).containsExactly("avatars/" + id);
        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(images.get("avatars/" + id)));
        assertThat(stored.getWidth()).isEqualTo(512);
        assertThat(stored.getHeight()).isEqualTo(512);
        assertThat(avatarOf(acc.accessToken())).as("GET /me thấy ảnh").isEqualTo(url);
        assertThat(jdbc.queryForObject("select avatar_url from users where email = ?", String.class, acc.email()))
                .isEqualTo(url);
    }

    @Test
    @DisplayName("Tải ảnh PNG (kể cả có độ trong suốt) cũng được")
    void uploadPng() throws IOException {
        var acc = newVerifiedAccount();
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB), "png", out);

        var r = upload(acc.accessToken(), out.toByteArray(), "a.png", "image/png");

        assertThat(r.status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Tải ảnh mới là GHI ĐÈ cùng một tên, URL mới khác URL cũ, không để ảnh cũ mồ côi")
    void reuploadOverwrites() throws IOException {
        var acc = newVerifiedAccount();
        String first = uploadJpeg(acc.accessToken()).at("$.avatarUrl");

        String second = uploadJpeg(acc.accessToken()).at("$.avatarUrl");

        assertThat(second).isNotEqualTo(first);
        assertThat(images.storedCount()).as("vẫn chỉ một ảnh").isEqualTo(1);
        assertThat(images.uploads()).hasSize(2).containsOnly("avatars/" + userId(acc.email()));
        assertThat(avatarOf(acc.accessToken())).isEqualTo(second);
    }

    @Test
    @DisplayName("Mỗi người một ảnh riêng, tên theo id lấy từ TOKEN: người này không ghi đè được ảnh người kia")
    void usersHaveSeparateAvatars() throws IOException {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();

        uploadJpeg(a.accessToken());
        uploadJpeg(b.accessToken());

        assertThat(images.uploads()).containsExactlyInAnyOrder("avatars/" + userId(a.email()), "avatars/" + userId(b.email()));
        assertThat(avatarOf(a.accessToken())).isNotEqualTo(avatarOf(b.accessToken()));
    }

    @Test
    @DisplayName("Đăng nhập trả về hồ sơ có avatarUrl")
    void loginIncludesAvatar() throws IOException {
        var acc = newVerifiedAccount();
        String url = uploadJpeg(acc.accessToken()).at("$.avatarUrl");

        var r = loginRaw(acc.email(), acc.password(), "D");

        assertThat(r.<String>at("$.user.avatarUrl")).isEqualTo(url);
    }

    @Test
    @DisplayName("File không phải ảnh (đặt tên .jpg, khai image/jpeg), GIF, rỗng, quá nhỏ: 400 INVALID_IMAGE và KHÔNG gửi gì lên kho")
    void invalidFilesRejected() throws IOException {
        var acc = newVerifiedAccount();
        String t = acc.accessToken();

        var fakeJpg = upload(t, "<html>khong phai anh</html>".getBytes(StandardCharsets.UTF_8), "anh.jpg", "image/jpeg");
        var gif = upload(t, image(200, 200, "gif"), "anh.gif", "image/gif");
        var empty = upload(t, new byte[0], "anh.jpg", "image/jpeg");
        var tiny = upload(t, image(20, 20, "png"), "anh.png", "image/png");

        for (var r : new Api.Resp[] {fakeJpg, gif, empty, tiny}) {
            assertThat(r.status()).as(r.body()).isEqualTo(400);
            assertThat(r.code()).isEqualTo("INVALID_IMAGE");
        }
        assertThat(images.uploads()).isEmpty();
        assertThat(avatarOf(t)).isNull();
    }

    @Test
    @DisplayName("Thiếu phần 'file' hoặc gửi JSON thay vì form: 400 / 415, không phải 500")
    void wrongRequestShape() {
        var acc = newVerifiedAccount();

        var wrongPart = api.postMultipart("/api/users/me/avatar", "anh", "a.jpg", "image/jpeg", new byte[] {1, 2, 3},
                acc.accessToken());
        var json = api.send("POST", "/api/users/me/avatar", "{}", acc.accessToken(), java.util.Map.of());

        assertThat(wrongPart.status()).isEqualTo(400);
        assertThat(json.status()).isEqualTo(415);
    }

    @Test
    @DisplayName("File quá 2 MB: 413 PAYLOAD_TOO_LARGE")
    void tooLarge() {
        var acc = newVerifiedAccount();
        byte[] big = new byte[2_300_000];
        new Random(7).nextBytes(big);

        var r = upload(acc.accessToken(), big, "to.jpg", "image/jpeg");

        assertThat(r.status()).isEqualTo(413);
        assertThat(r.code()).isEqualTo("PAYLOAD_TOO_LARGE");
        assertThat(images.uploads()).isEmpty();
    }

    @Test
    @DisplayName("Chưa đăng nhập hoặc token sai: 401")
    void requiresLogin() throws IOException {
        assertThat(upload(null, image(200, 200, "jpg"), "a.jpg", "image/jpeg").status()).isEqualTo(401);
        assertThat(upload("token-gia", image(200, 200, "jpg"), "a.jpg", "image/jpeg").status()).isEqualTo(401);
        assertThat(api.delete("/api/users/me/avatar", null).status()).isEqualTo(401);
        assertThat(images.uploads()).isEmpty();
    }

    @Test
    @DisplayName("Kho ảnh (Cloudinary) lỗi: 502 AVATAR_UPLOAD_FAILED, ảnh cũ trong hồ sơ KHÔNG bị mất")
    void storageFailureKeepsOldAvatar() throws IOException {
        var acc = newVerifiedAccount();
        String old = uploadJpeg(acc.accessToken()).at("$.avatarUrl");
        images.setFailing(true);

        var r = uploadJpeg(acc.accessToken());

        assertThat(r.status()).isEqualTo(502);
        assertThat(r.code()).isEqualTo("AVATAR_UPLOAD_FAILED");
        assertThat(r.body()).doesNotContain("Cloudinary lỗi");                 // không lộ chi tiết nội bộ
        images.setFailing(false);
        assertThat(avatarOf(acc.accessToken())).isEqualTo(old);
    }

    @Test
    @DisplayName("Xóa ảnh: 204, ảnh bị xóa trên kho, avatarUrl về null; xóa lần nữa vẫn 204 và không gọi kho")
    void deleteAvatar() throws IOException {
        var acc = newVerifiedAccount();
        uploadJpeg(acc.accessToken());
        String name = "avatars/" + userId(acc.email());

        assertThat(api.delete("/api/users/me/avatar", acc.accessToken()).status()).isEqualTo(204);

        assertThat(images.deletes()).containsExactly(name);
        assertThat(images.get(name)).isNull();
        assertThat(avatarOf(acc.accessToken())).isNull();

        assertThat(api.delete("/api/users/me/avatar", acc.accessToken()).status()).isEqualTo(204);
        assertThat(images.deletes()).as("không gọi kho lần nữa").hasSize(1);
    }

    @Test
    @DisplayName("Xóa mà kho lỗi: 502 AVATAR_DELETE_FAILED và hồ sơ GIỮ NGUYÊN ảnh (thử lại được)")
    void deleteFailureKeepsAvatar() throws IOException {
        var acc = newVerifiedAccount();
        String url = uploadJpeg(acc.accessToken()).at("$.avatarUrl");
        images.setFailing(true);

        var r = api.delete("/api/users/me/avatar", acc.accessToken());

        assertThat(r.status()).isEqualTo(502);
        assertThat(r.code()).isEqualTo("AVATAR_DELETE_FAILED");
        images.setFailing(false);
        assertThat(avatarOf(acc.accessToken())).isEqualTo(url);
        assertThat(api.delete("/api/users/me/avatar", acc.accessToken()).status()).as("thử lại thành công").isEqualTo(204);
    }

    @Test
    @DisplayName("Giới hạn 10 lần tải mỗi giờ mỗi người; lần 11 bị 429 và không gửi thêm lên kho; người khác không bị ảnh hưởng")
    void rateLimit() throws IOException {
        var acc = newVerifiedAccount();
        var other = newVerifiedAccount();
        byte[] img = image(100, 100, "jpg");

        for (int i = 0; i < 10; i++) {
            assertThat(upload(acc.accessToken(), img, "a.jpg", "image/jpeg").status()).as("lần %d", i + 1).isEqualTo(200);
        }
        var blocked = upload(acc.accessToken(), img, "a.jpg", "image/jpeg");

        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(images.uploads()).hasSize(10);
        assertThat(upload(other.accessToken(), img, "a.jpg", "image/jpeg").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Tải ảnh không làm đổi các trường hồ sơ khác")
    void otherFieldsUntouched() throws IOException {
        var acc = newVerifiedAccount();

        var r = uploadJpeg(acc.accessToken());

        assertThat(r.<String>at("$.displayName")).isEqualTo("Ten Test");
        assertThat(r.<String>at("$.level")).isEqualTo("B1");
        assertThat(r.<Integer>at("$.dailyGoalMinutes")).isEqualTo(10);
        assertThat(r.body()).doesNotContainIgnoringCase("password");
    }
}
