package com.pairup.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.common.error.ApiException;
import com.pairup.user.service.AvatarImageProcessor;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bộ xử lý ảnh đại diện (không cần Spring hay Docker): kiểm tra loại file thật, kích thước, cắt vuông, xóa EXIF. */
class AvatarImageProcessorTest {

    private final AvatarImageProcessor processor = new AvatarImageProcessor();

    private static byte[] encode(BufferedImage img, String format) throws IOException {
        var out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(img, format, out)).as("ghi %s", format).isTrue();
        return out.toByteArray();
    }

    private static BufferedImage solid(int w, int h, Color c, int type) {
        BufferedImage img = new BufferedImage(w, h, type);
        Graphics2D g = img.createGraphics();
        g.setColor(c);
        g.fillRect(0, 0, w, h);
        g.dispose();
        return img;
    }

    private static BufferedImage decode(byte[] jpeg) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(jpeg));
    }

    private static boolean isJpeg(byte[] b) {
        return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private void assertInvalid(byte[] data) {
        assertThatThrownBy(() -> processor.toAvatarJpeg(data))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(400);
                    assertThat(e.getCode()).isEqualTo("INVALID_IMAGE");
                });
    }

    @Test
    @DisplayName("Ảnh lớn không vuông: đầu ra là JPEG vuông đúng 512x512")
    void largeLandscapeBecomes512Square() throws IOException {
        byte[] out = processor.toAvatarJpeg(encode(solid(1600, 900, Color.BLUE, BufferedImage.TYPE_INT_RGB), "jpg"));

        assertThat(isJpeg(out)).isTrue();
        var img = decode(out);
        assertThat(img.getWidth()).isEqualTo(512);
        assertThat(img.getHeight()).isEqualTo(512);
    }

    @Test
    @DisplayName("Ảnh nhỏ hơn 512: giữ cỡ gốc theo cạnh ngắn, không phóng to")
    void smallImageIsNotUpscaled() throws IOException {
        byte[] out = processor.toAvatarJpeg(encode(solid(200, 120, Color.RED, BufferedImage.TYPE_INT_RGB), "png"));

        var img = decode(out);
        assertThat(img.getWidth()).isEqualTo(120);
        assertThat(img.getHeight()).isEqualTo(120);
    }

    @Test
    @DisplayName("Cắt đúng phần GIỮA: ảnh ngang nửa đỏ nửa xanh cho ra ảnh vuông đỏ bên trái, xanh bên phải")
    void cropsTheCenter() throws IOException {
        BufferedImage wide = new BufferedImage(300, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = wide.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 150, 100);
        g.setColor(Color.BLUE);
        g.fillRect(150, 0, 150, 100);
        g.dispose();

        var img = decode(processor.toAvatarJpeg(encode(wide, "png")));      // cắt x từ 100 đến 200, cỡ 100x100

        Color left = new Color(img.getRGB(10, 50));
        Color right = new Color(img.getRGB(90, 50));
        assertThat(left.getRed()).isGreaterThan(200);
        assertThat(left.getBlue()).isLessThan(60);
        assertThat(right.getBlue()).isGreaterThan(200);
        assertThat(right.getRed()).isLessThan(60);
    }

    @Test
    @DisplayName("PNG trong suốt: đặt lên nền TRẮNG (JPEG không có độ trong suốt)")
    void transparentPngGetsWhiteBackground() throws IOException {
        BufferedImage transparent = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);   // toàn điểm trong suốt

        var img = decode(processor.toAvatarJpeg(encode(transparent, "png")));

        Color c = new Color(img.getRGB(50, 50));
        assertThat(c.getRed()).isGreaterThan(240);
        assertThat(c.getGreen()).isGreaterThan(240);
        assertThat(c.getBlue()).isGreaterThan(240);
    }

    @Test
    @DisplayName("Dữ liệu EXIF (vị trí GPS...) chèn trong file JPEG gốc bị xóa sạch khỏi kết quả")
    void exifIsStripped() throws IOException {
        byte[] jpeg = encode(solid(200, 200, Color.GREEN, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] payload = "Exif\0\0GPS-SECRET-LAT-10.77".getBytes(StandardCharsets.ISO_8859_1);
        var withExif = new ByteArrayOutputStream();
        withExif.write(jpeg, 0, 2);                                            // SOI
        withExif.write(0xFF);
        withExif.write(0xE1);                                                  // APP1 (nơi chứa EXIF)
        withExif.write((payload.length + 2) >> 8);
        withExif.write((payload.length + 2) & 0xFF);
        withExif.write(payload);
        withExif.write(jpeg, 2, jpeg.length - 2);
        assertThat(new String(withExif.toByteArray(), StandardCharsets.ISO_8859_1)).contains("GPS-SECRET");

        byte[] out = processor.toAvatarJpeg(withExif.toByteArray());

        String text = new String(out, StandardCharsets.ISO_8859_1);
        assertThat(text).doesNotContain("GPS-SECRET").doesNotContain("Exif");
        assertThat(decode(out)).isNotNull();
    }

    @Test
    @DisplayName("File không phải ảnh bị từ chối dù được đặt tên .jpg: văn bản, HTML/script, byte ngẫu nhiên")
    void nonImagesRejected() {
        assertInvalid("đây là văn bản, không phải ảnh".getBytes(StandardCharsets.UTF_8));
        assertInvalid("<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
        assertInvalid("<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8));
        byte[] random = new byte[5000];
        new Random(1).nextBytes(random);
        assertInvalid(random);
    }

    @Test
    @DisplayName("Rỗng hoặc null: bị từ chối")
    void emptyRejected() {
        assertInvalid(new byte[0]);
        assertThatThrownBy(() -> processor.toAvatarJpeg(null)).isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("Ảnh đúng định dạng nhưng KHÔNG phải JPEG/PNG (GIF, BMP): bị từ chối")
    void otherImageFormatsRejected() throws IOException {
        assertInvalid(encode(solid(100, 100, Color.RED, BufferedImage.TYPE_INT_RGB), "gif"));
        assertInvalid(encode(solid(100, 100, Color.RED, BufferedImage.TYPE_INT_RGB), "bmp"));
    }

    @Test
    @DisplayName("Ảnh bị cắt dở hoặc hỏng giữa chừng: bị từ chối, không phải lỗi 500")
    void truncatedRejected() throws IOException {
        byte[] jpeg = encode(solid(300, 300, Color.ORANGE, BufferedImage.TYPE_INT_RGB), "jpg");
        byte[] png = encode(solid(300, 300, Color.ORANGE, BufferedImage.TYPE_INT_RGB), "png");

        assertInvalid(Arrays.copyOf(jpeg, 20));                                // chỉ còn đầu file
        assertInvalid(Arrays.copyOf(png, png.length / 2));
        byte[] garbled = png.clone();
        Arrays.fill(garbled, 60, 120, (byte) 0x7F);                            // làm hỏng phần dữ liệu ảnh
        assertThatThrownBy(() -> processor.toAvatarJpeg(garbled)).isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("Ảnh quá nhỏ (dưới 64x64) bị từ chối; vừa đủ 64x64 thì nhận")
    void tooSmallRejected() throws IOException {
        assertInvalid(encode(solid(32, 32, Color.RED, BufferedImage.TYPE_INT_RGB), "png"));
        assertInvalid(encode(solid(500, 63, Color.RED, BufferedImage.TYPE_INT_RGB), "png"));

        byte[] ok = processor.toAvatarJpeg(encode(solid(64, 64, Color.RED, BufferedImage.TYPE_INT_RGB), "png"));
        assertThat(decode(ok).getWidth()).isEqualTo(64);
    }

    @Test
    @DisplayName("Ảnh quá lớn về điểm ảnh bị từ chối TRƯỚC khi giải mã (chặn ảnh bom giải nén): file nhỏ nhưng 4096x4096 hay 10000x80")
    void decompressionBombRejected() throws IOException {
        // Ảnh đơn sắc nén cực nhỏ nhưng giải mã ra hàng chục MB: kích thước khai trong header phải bị chặn trước khi đọc điểm ảnh
        byte[] huge = encode(new BufferedImage(4096, 4096, BufferedImage.TYPE_BYTE_BINARY), "png");
        assertThat(huge.length).as("file nhỏ").isLessThan(200_000);
        assertInvalid(huge);

        assertInvalid(encode(new BufferedImage(10_000, 80, BufferedImage.TYPE_BYTE_BINARY), "png"));
    }
}
