package com.example.pairup.core;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Chuẩn bị ảnh người dùng chọn để tải lên làm ảnh đại diện: giải mã, XOAY ĐÚNG CHIỀU, thu nhỏ, nén JPEG, đảm bảo nhẹ hơn giới hạn 2 MB của server.
 *
 * <p>Vì sao app phải làm việc này (chứ không gửi nguyên file): ảnh chụp bằng máy thường nặng 3 đến 8 MB (vượt 2 MB), và server không đọc cờ xoay
 * EXIF nên ảnh chụp dọc có thể bị nằm ngang. Giải mã thành Bitmap rồi nén lại thì ảnh đã đúng chiều, không còn EXIF (cũng xóa luôn vị trí GPS).
 * Server vẫn tự cắt vuông 512 px nên app chỉ cần thu nhỏ, không cần cắt.</p>
 *
 * <p>Chạy việc nặng (giải mã, nén): GỌI Ở LUỒNG NỀN, không gọi ở main thread.</p>
 */
public final class ImageCompressor {

    /** Nhẹ hơn 2 MB của server một chút để chừa chỗ cho phần đầu của yêu cầu multipart. */
    public static final long MAX_UPLOAD_BYTES = 1_800_000L;

    /** Các lần thử, từ đẹp nhất tới nhẹ nhất: {cạnh dài tối đa (px), chất lượng JPEG}. Dừng ở lần đầu đủ nhẹ. */
    private static final int[][] ATTEMPTS = {{1600, 85}, {1280, 80}, {1024, 75}, {800, 70}, {640, 60}};

    private ImageCompressor() {
    }

    /** Ảnh không đọc được hoặc không thu nhỏ nổi dưới giới hạn; {@link #getMessage()} là câu tiếng Việt hiển thị được ngay. */
    public static final class ImageException extends IOException {
        public ImageException(String message) {
            super(message);
        }
    }

    /**
     * Đọc ảnh ở {@code uri} (JPEG, PNG... do bộ chọn ảnh của hệ thống trả về) và trả về byte JPEG nhẹ hơn {@link #MAX_UPLOAD_BYTES}.
     * Ảnh PNG có nền trong suốt được đặt lên nền trắng (JPEG không có độ trong suốt).
     */
    public static byte[] toAvatarJpeg(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) {
                throw unreadable();
            }
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw unreadable();
        }

        // Giải mã ngay ở kích thước đã giảm (inSampleSize) để không tốn RAM với ảnh 12 megapixel
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, ATTEMPTS[0][0]);
        Bitmap decoded;
        try (InputStream in = resolver.openInputStream(uri)) {
            decoded = in == null ? null : BitmapFactory.decodeStream(in, null, opts);
        } catch (OutOfMemoryError e) {
            throw new ImageException("Ảnh quá lớn, hãy chọn ảnh khác.");
        }
        if (decoded == null) {
            throw unreadable();
        }

        Bitmap upright = flatten(rotate(decoded, readOrientation(resolver, uri)));
        try {
            for (int[] attempt : ATTEMPTS) {
                int[] size = fitWithin(upright.getWidth(), upright.getHeight(), attempt[0]);
                Bitmap scaled = size[0] == upright.getWidth() && size[1] == upright.getHeight()
                        ? upright
                        : Bitmap.createScaledBitmap(upright, size[0], size[1], true);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, attempt[1], out);
                if (scaled != upright) {
                    scaled.recycle();
                }
                if (out.size() <= MAX_UPLOAD_BYTES) {
                    return out.toByteArray();
                }
            }
        } finally {
            upright.recycle();
        }
        throw new ImageException("Ảnh quá lớn, hãy chọn ảnh khác.");
    }

    // ------------------------------------------------------------------ phần tính toán thuần (kiểm thử được trên JVM)

    /**
     * Hệ số giảm khi giải mã (lũy thừa của 2): lớn nhất sao cho cạnh dài sau khi giảm vẫn KHÔNG nhỏ hơn {@code maxSide}.
     * Ví dụ ảnh 4000x3000 với maxSide 1600 cho 2 (ra 2000x1500), sau đó mới thu nhỏ mịn xuống 1600.
     */
    static int sampleSizeFor(int width, int height, int maxSide) {
        int longest = Math.max(width, height);
        int sample = 1;
        while (longest / (sample * 2) >= maxSide) {
            sample *= 2;
        }
        return sample;
    }

    /** Kích thước sau khi thu nhỏ để cạnh dài tối đa {@code maxSide}, giữ tỉ lệ, KHÔNG phóng to ảnh đã nhỏ hơn. */
    static int[] fitWithin(int width, int height, int maxSide) {
        int longest = Math.max(width, height);
        if (longest <= maxSide) {
            return new int[]{width, height};
        }
        double ratio = (double) maxSide / longest;
        return new int[]{Math.max(1, (int) Math.round(width * ratio)), Math.max(1, (int) Math.round(height * ratio))};
    }

    // ------------------------------------------------------------------ nội bộ (cần Android)

    private static ImageException unreadable() {
        return new ImageException("Không đọc được ảnh này. Hãy chọn ảnh JPEG hoặc PNG khác.");
    }

    private static int readOrientation(ContentResolver resolver, Uri uri) {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) {
                return ExifInterface.ORIENTATION_NORMAL;
            }
            return new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException | RuntimeException e) {
            return ExifInterface.ORIENTATION_NORMAL;       // không đọc được thông tin xoay thì coi như ảnh đã đúng chiều
        }
    }

    /** Xoay/lật ảnh theo cờ EXIF để nó đúng chiều thật. */
    private static Bitmap rotate(Bitmap source, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.postRotate(90);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.postRotate(180);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.postRotate(270);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.postScale(1, -1);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.postRotate(90);
                m.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.postRotate(270);
                m.postScale(-1, 1);
                break;
            default:
                return source;
        }
        Bitmap rotated = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), m, true);
        if (rotated != source) {
            source.recycle();
        }
        return rotated;
    }

    /** Ảnh có kênh trong suốt (PNG) thì đặt lên nền trắng, vì JPEG không có độ trong suốt (nếu không, vùng trong suốt thành đen). */
    private static Bitmap flatten(Bitmap source) {
        if (!source.hasAlpha()) {
            return source;
        }
        Bitmap flat = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(flat);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(source, 0, 0, null);
        source.recycle();
        return flat;
    }
}
