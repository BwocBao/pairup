package com.pairup.user.service;

import com.pairup.common.error.ApiException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Biến file người dùng gửi lên thành ảnh đại diện CHUẨN: vuông, tối đa 512x512, JPEG. Server tự giải mã rồi mã hóa
 * lại thay vì chuyển nguyên file lên Cloudinary, vì:
 * 1. KHÔNG TIN loại file mà client khai (đuôi tên file, header Content-Type đều giả được). Ta nhìn vào chính nội dung:
 *    ImageIO nhận ra định dạng bằng các byte đầu file. File không phải ảnh JPEG/PNG thật thì bị từ chối.
 * 2. Chặn ảnh "bom giải nén": file nhỏ nhưng kích thước điểm ảnh khổng lồ làm cạn bộ nhớ khi giải mã. Ta đọc kích
 *    thước từ phần đầu file TRƯỚC khi giải mã và từ chối nếu quá lớn.
 * 3. Mã hóa lại là xóa sạch dữ liệu EXIF (có thể chứa vị trí GPS, tên máy ảnh) và mọi dữ liệu lạ giấu trong file.
 * 4. Mọi avatar cùng kích thước và định dạng, nhẹ (khoảng vài chục KB), app tải nhanh.
 *
 * Hạn chế biết trước: không đọc cờ xoay EXIF, nên ảnh chụp bằng điện thoại giữ cờ xoay có thể bị nằm ngang. App Android
 * nên gửi ảnh đã nén từ Bitmap (Bitmap.compress), vốn đã xoay đúng chiều và không có EXIF.
 */
@Component
public class AvatarImageProcessor {

    /** Cạnh của ảnh đầu ra (nhỏ hơn thì giữ nguyên, không phóng to). */
    static final int OUTPUT_SIZE = 512;
    /** Cạnh dài nhất của ảnh chụp màn hình đầu ra: đủ đọc chữ trên màn hình điện thoại, vẫn nhẹ (vài trăm KB). */
    static final int SCREENSHOT_MAX_SIDE = 1600;
    /** Ảnh nhỏ hơn mức này (mỗi cạnh) coi là quá nhỏ để làm ảnh đại diện. */
    static final int MIN_SIDE = 64;
    /** Giới hạn kích thước điểm ảnh đầu vào để chặn ảnh bom giải nén (4096x4096 ~ 16 triệu điểm ảnh ~ 64 MB RAM). */
    static final int MAX_SIDE = 4096;
    static final long MAX_PIXELS = 16_000_000L;
    private static final float JPEG_QUALITY = 0.85f;

    /**
     * Các bước:
     * (1) tìm bộ đọc ảnh theo nội dung file, chỉ nhận JPEG và PNG;
     * (2) đọc kích thước, từ chối quá nhỏ / quá lớn;
     * (3) giải mã; (4) cắt hình vuông ở giữa; (5) thu nhỏ về tối đa 512; (6) mã hóa JPEG.
     * Ảnh PNG trong suốt được đặt lên nền trắng vì JPEG không có độ trong suốt.
     */
    public byte[] toAvatarJpeg(byte[] data) {
        return toJpeg(data, MIN_SIDE, AvatarImageProcessor::squareAndScale);
    }

    /**
     * Ảnh chụp màn hình đính kèm góp ý (xem FeedbackService): cùng cách kiểm tra như ảnh đại diện (nhìn nội dung file, chặn ảnh bom giải nén,
     * mã hóa lại JPEG nên sạch EXIF) nhưng GIỮ TỈ LỆ KHUNG HÌNH, không cắt: ảnh có cạnh dài hơn {@value #SCREENSHOT_MAX_SIDE} điểm ảnh được thu nhỏ
     * cho cạnh dài vừa bằng mức đó (ảnh nhỏ hơn giữ nguyên, không phóng to). Cắt vuông sẽ làm mất phần quan trọng của màn hình.
     */
    public byte[] toScreenshotJpeg(byte[] data) {
        return toJpeg(data, MIN_SIDE, AvatarImageProcessor::fitInside);
    }

    /** Phần chung của hai loại ảnh: kiểm tra và giải mã (các bước 1 đến 3 ở trên), rồi {@code shape} biến thành ảnh đầu ra và mã hóa JPEG. */
    private byte[] toJpeg(byte[] data, int minSide, java.util.function.UnaryOperator<BufferedImage> shape) {
        if (data == null || data.length == 0) {
            throw invalid("Tệp ảnh rỗng");
        }
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw invalid("Tệp không phải ảnh JPEG hoặc PNG hợp lệ");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase();
                if (!format.equals("jpeg") && !format.equals("png")) {
                    throw invalid("Chỉ nhận ảnh JPEG hoặc PNG");
                }
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w < minSide || h < minSide) {
                    throw invalid("Ảnh quá nhỏ, cần tối thiểu " + minSide + "x" + minSide + " điểm ảnh");
                }
                if (w > MAX_SIDE || h > MAX_SIDE || (long) w * h > MAX_PIXELS) {
                    throw invalid("Ảnh quá lớn, tối đa " + MAX_SIDE + "x" + MAX_SIDE + " điểm ảnh");
                }
                BufferedImage source = reader.read(0);
                return encodeJpeg(shape.apply(source));
            } finally {
                reader.dispose();
            }
        } catch (ApiException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Ảnh hỏng, bị cắt dở, hoặc hệ màu mà ImageIO không đọc được (như JPEG CMYK)
            throw invalid("Không đọc được ảnh, tệp có thể bị hỏng");
        }
    }

    /** Cắt hình vuông ở giữa rồi thu về tối đa 512, vẽ lên nền trắng (xóa độ trong suốt). */
    private static BufferedImage squareAndScale(BufferedImage src) {
        int side = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - side) / 2;
        int y = (src.getHeight() - side) / 2;
        int out = Math.min(side, OUTPUT_SIZE);
        BufferedImage result = new BufferedImage(out, out, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = result.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, out, out, x, y, x + side, y + side, Color.WHITE, null);
        } finally {
            g.dispose();
        }
        return result;
    }

    /** Thu nhỏ cho cạnh dài vừa bằng {@link #SCREENSHOT_MAX_SIDE} (giữ tỉ lệ, không phóng to), vẽ lên nền trắng (xóa độ trong suốt). */
    private static BufferedImage fitInside(BufferedImage src) {
        int longest = Math.max(src.getWidth(), src.getHeight());
        double scale = longest > SCREENSHOT_MAX_SIDE ? (double) SCREENSHOT_MAX_SIDE / longest : 1.0;
        int w = Math.max(1, (int) Math.round(src.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(src.getHeight() * scale));
        BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = result.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, Color.WHITE, null);
        } finally {
            g.dispose();
        }
        return result;
    }

    /**
     * Mã hóa ảnh thành JPEG với chất lượng cố định JPEG_QUALITY. Dùng ImageWriter trực tiếp (không dùng ImageIO.write) vì chỉ cách này mới đặt được
     * chất lượng nén. Ghi vào bộ nhớ (không tạo tệp tạm) và luôn dispose writer để không rò rỉ tài nguyên gốc.
     */
    private static byte[] encodeJpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
                writer.setOutput(out);
                writer.write(null, new IIOImage(image, null, null), param);
            }
            return bytes.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", message);
    }
}
