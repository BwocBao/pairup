package com.pairup.common.storage;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Lưu ảnh lên Cloudinary (dịch vụ lưu và phân phối ảnh qua CDN). Bật bằng pairup.storage.mode = cloudinary.
 *
 * VÌ SAO DÙNG CLOUDINARY: ảnh không nằm trên VPS (đỡ dung lượng ổ, không phải tự dựng Nginx phục vụ ảnh), người dùng
 * tải ảnh từ máy chủ CDN gần họ. Gói miễn phí đủ cho đồ án.
 *
 * TÊN ẢNH: public_id = {thư mục gốc}/{name}, ví dụ "pairup-dev/avatars/42". Thư mục gốc theo môi trường
 * (CLOUDINARY_FOLDER) để máy dev và máy chạy thật dùng chung một tài khoản Cloudinary mà không ghi đè ảnh của nhau.
 * Tên cố định + overwrite = tải ảnh mới thì thay ảnh cũ. invalidate = báo CDN bỏ bản cũ khỏi bộ nhớ đệm.
 * Mỗi lần ghi đè Cloudinary tăng "version" trong URL (…/v1712345678/…), nên URL mới khác URL cũ và app không bị dính ảnh cũ.
 *
 * BẢO MẬT: api_secret chỉ nằm trong biến môi trường, KHÔNG được ghi vào log hay trả cho client. Mọi lệnh gọi đều đi
 * từ server (chữ ký tạo bằng api_secret), app Android không bao giờ biết khóa Cloudinary.
 */
@Component
@ConditionalOnProperty(prefix = "pairup.storage", name = "mode", havingValue = "cloudinary")
public class CloudinaryImageStorage implements ImageStorage {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryImageStorage.class);

    private final Cloudinary cloudinary;
    private final String folder;

    public CloudinaryImageStorage(
            @Value("${pairup.storage.cloudinary.cloud-name:}") String cloudName,
            @Value("${pairup.storage.cloudinary.api-key:}") String apiKey,
            @Value("${pairup.storage.cloudinary.api-secret:}") String apiSecret,
            @Value("${pairup.storage.cloudinary.folder:pairup-dev}") String folder,
            @Value("${pairup.storage.cloudinary.upload-prefix:}") String uploadPrefix) {
        // Thiếu khóa thì dừng ngay lúc khởi động với thông báo rõ ràng, tốt hơn là chạy rồi lỗi mơ hồ lúc người dùng tải ảnh
        if (cloudName.isBlank() || apiKey.isBlank() || apiSecret.isBlank()) {
            throw new IllegalStateException("STORAGE_MODE=cloudinary cần đủ ba biến môi trường "
                    + "CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, CLOUDINARY_API_SECRET");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> config = ObjectUtils.asMap(
                "cloud_name", cloudName,
                "api_key", apiKey,
                "api_secret", apiSecret,
                "secure", true,                  // luôn trả đường dẫn https
                "connection_timeout", 5,         // giây; không để một lần tải ảnh treo luồng xử lý quá lâu
                "timeout", 20);
        // upload-prefix chỉ dùng trong test để trỏ về máy chủ Cloudinary giả; khi chạy thật để trống
        if (!uploadPrefix.isBlank()) {
            config.put("upload_prefix", uploadPrefix);
        }
        this.cloudinary = new Cloudinary(config);
        this.folder = folder.replaceAll("^/+|/+$", "");
    }

    private String publicId(String name) {
        return folder + "/" + name;
    }

    /**
     * Gửi ảnh lên Cloudinary và trả đường dẫn https. Thư viện ném RuntimeException khi Cloudinary từ chối
     * (sai khóa, hết hạn mức...) và IOException khi lỗi mạng; ta gộp cả hai thành ImageStorageException.
     */
    @Override
    public String upload(String name, byte[] jpeg) {
        try {
            Map<?, ?> result = cloudinary.uploader().upload(jpeg, ObjectUtils.asMap(
                    "public_id", publicId(name),
                    "overwrite", true,
                    "invalidate", true,
                    "resource_type", "image",
                    "unique_filename", false,
                    "use_filename", false));
            Object url = result.get("secure_url");
            if (!(url instanceof String s) || s.isBlank()) {
                throw new ImageStorageException("Cloudinary không trả secure_url");
            }
            return s;
        } catch (ImageStorageException e) {
            throw e;
        } catch (Exception e) {
            // Chỉ ghi thông báo lỗi, không ghi cấu hình (có api_secret)
            log.error("Tải ảnh {} lên Cloudinary thất bại: {}", name, e.getMessage());
            throw new ImageStorageException("Tải ảnh lên Cloudinary thất bại", e);
        }
    }

    /** Xóa ảnh. Kết quả "ok" hoặc "not found" đều là thành công (ảnh không còn nữa). */
    @Override
    public void delete(String name) {
        try {
            cloudinary.uploader().destroy(publicId(name), ObjectUtils.asMap(
                    "invalidate", true, "resource_type", "image"));
        } catch (Exception e) {
            log.error("Xóa ảnh {} trên Cloudinary thất bại: {}", name, e.getMessage());
            throw new ImageStorageException("Xóa ảnh trên Cloudinary thất bại", e);
        }
    }
}
