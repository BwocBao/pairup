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
 * TÍCH HỢP CLOUDINARY (Dịch vụ lưu trữ mây & CDN)
 *
 * [CÔNG TẮC THÔNG MINH]: @ConditionalOnProperty
 * - Class này chỉ được Spring Boot "đánh thức" và cấp phát RAM nếu trong application.yaml
 *   có dòng cấu hình: pairup.storage.mode = cloudinary. Ngược lại, nó sẽ ngủ đông.
 *
 * CHIẾN LƯỢC THIẾT KẾ & BẢO MẬT:
 * 1. Chống lỗi ngầm (Fail-Fast): Thiếu cấu hình là ngắt app ngay lúc khởi động,
 *    không để cảnh "app chạy được nửa chừng mới báo lỗi".
 * 2. Bảo mật tuyệt đối: api_secret chỉ lưu trên Server, tuyệt đối không lộ ra Frontend.
 * 3. Timeout an toàn: connection_timeout = 5s để nếu Cloudinary lag, API chủ động ngắt,
 *    giải phóng luồng (thread), cứu Server khỏi nguy cơ chết chùm.
 */
@Component
@ConditionalOnProperty(prefix = "pairup.storage", name = "mode", havingValue = "cloudinary")
public class CloudinaryImageStorage implements ImageStorage {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryImageStorage.class);

    private final Cloudinary cloudinary;
    private final String folder;

    /**
     * @Value("${...:default}"): Dấu ":" dùng để gán giá trị mặc định nếu yaml không cấu hình.
     * VD: Không cấu hình folder thì tự lấy tên "pairup-dev".
     * Dấu ":" đứng một mình ở cuối (upload-prefix:) nghĩa là mặc định là chuỗi rỗng "".
     */
    public CloudinaryImageStorage(
            @Value("${pairup.storage.cloudinary.cloud-name:}") String cloudName,
            @Value("${pairup.storage.cloudinary.api-key:}") String apiKey,
            @Value("${pairup.storage.cloudinary.api-secret:}") String apiSecret,
            @Value("${pairup.storage.cloudinary.folder:pairup-dev}") String folder,
            @Value("${pairup.storage.cloudinary.upload-prefix:}") String uploadPrefix) {

        // Fail-Fast: Thiếu khóa là ném lỗi dừng khởi động ngay lập tức
        if (cloudName.isBlank() || apiKey.isBlank() || apiSecret.isBlank()) {
            throw new IllegalStateException("STORAGE_MODE=cloudinary cần đủ ba biến môi trường "
                    + "CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, CLOUDINARY_API_SECRET");
        }

        // @SuppressWarnings: Yêu cầu IDE (IntelliJ/Eclipse) không gạch vàng cảnh báo ép kiểu
        // ObjectUtils.asMap: Cú pháp viết tắt cực nhanh để tạo Map Key-Value của Cloudinary
        @SuppressWarnings("unchecked")
        Map<String, Object> config = ObjectUtils.asMap(
                "cloud_name", cloudName,
                "api_key", apiKey,
                "api_secret", apiSecret,
                "secure", true,                  // luôn trả đường dẫn https
                "connection_timeout", 5,         // Chống treo luồng mạng (5 giây)
                "timeout", 20);

        // upload-prefix chỉ dùng trong test để trỏ về máy chủ giả
        if (!uploadPrefix.isBlank()) {
            config.put("upload_prefix", uploadPrefix);
        }

        this.cloudinary = new Cloudinary(config);

        // Cắt gọt chuỗi (Regex): Dọn sạch các dấu gạch chéo dư thừa "/" ở đầu và cuối
        // Đề phòng trường hợp dev gõ nhầm cấu hình thành "//pairup-dev///"
        this.folder = folder.replaceAll("^/+|/+$", "");
    }

    private String publicId(String name) {
        return folder + "/" + name;
    }

    /**
     * TẢI ẢNH LÊN CLOUDINARY
     */
    @Override
    public String upload(String name, byte[] jpeg) {
        try {
            Map<?, ?> result = cloudinary.uploader().upload(jpeg, ObjectUtils.asMap(
                    "public_id", publicId(name),
                    "overwrite", true,      // QUAN TRỌNG: Ghi đè file cũ cùng tên để dọn rác
                    "invalidate", true,     // QUAN TRỌNG: Xóa bộ nhớ đệm (cache) trên toàn cầu để user thấy ảnh mới ngay lập tức
                    "resource_type", "image",
                    "unique_filename", false,
                    "use_filename", false));

            Object url = result.get("secure_url");

            // Cú pháp Pattern Matching (Java 16+): "(url instanceof String s)"
            // Gộp 2 bước: Kiểm tra xem url có phải kiểu String không, nếu phải thì ép kiểu gán luôn vào biến "s".
            // Rất gọn và tránh lỗi NullPointerException / ClassCastException.
            if (!(url instanceof String s) || s.isBlank()) {
                throw new ImageStorageException("Cloudinary không trả secure_url");
            }
            return s;

        } catch (ImageStorageException e) {
            throw e;
        } catch (Exception e) {
            // Ghi thông báo lỗi kèm stack trace của lỗi (tham số cuối cùng). Tuyệt đối KHÔNG log biến "config" vì chứa api_secret
            log.error("Tải ảnh {} lên Cloudinary thất bại: {}", name, e.getMessage(), e);
            throw new ImageStorageException("Tải ảnh lên Cloudinary thất bại", e);
        }
    }

    /**
     * XÓA ẢNH.
     * Nếu ảnh không tồn tại ("not found"), Cloudinary vẫn trả về thành công (coi như đã xóa).
     */
    @Override
    public void delete(String name) {
        try {
            cloudinary.uploader().destroy(publicId(name), ObjectUtils.asMap(
                    "invalidate", true, "resource_type", "image"));
        } catch (Exception e) {
            log.error("Xóa ảnh {} trên Cloudinary thất bại: {}", name, e.getMessage(), e);
            throw new ImageStorageException("Xóa ảnh trên Cloudinary thất bại", e);
        }
    }
}