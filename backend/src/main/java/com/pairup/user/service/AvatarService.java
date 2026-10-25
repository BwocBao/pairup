package com.pairup.user.service;

import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.common.storage.ImageStorage;
import com.pairup.common.storage.ImageStorageException;
import com.pairup.user.entity.User;
import java.io.IOException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * XỬ LÝ NGHIỆP VỤ ẢNH & KIẾN TRÚC PHÂN TÁN
 * LƯU Ý QUAN TRỌNG VỀ DATABASE TRANSACTION:
 * Class này cố tình KHÔNG ĐẶT `@Transactional` ở mức class. Vì quá trình gọi mạng
 * sang Cloudinary rất chậm. Nếu bọc Transaction cho toàn bộ hàm, connection tới Database
 * sẽ bị khóa (lock) ngâm trong nhiều giây -> Hệ thống sập ngay khi có đông người tải ảnh.
 */
@Service
public class AvatarService {

    private static final Logger log = LoggerFactory.getLogger(AvatarService.class);

    private final ProfileService profiles;
    private final AvatarImageProcessor processor;
    private final ImageStorage storage;
    private final RateLimiter rateLimiter;

    @Value("${pairup.rate-limit.avatar-per-hour}") private int avatarPerHour;

    public AvatarService(ProfileService profiles, AvatarImageProcessor processor, ImageStorage storage,
                         RateLimiter rateLimiter) {
        this.profiles = profiles;
        this.processor = processor;
        this.storage = storage;
        this.rateLimiter = rateLimiter;
    }

    /** Tên logic của ảnh trong ImageStorage. Cố định theo id người dùng nên tải ảnh mới là ghi đè ảnh cũ. */
    static String imageName(Long userId) {
        return "avatars/" + userId;
    }

    /**
     * TẢI LÊN VÀ CẬP NHẬT ẢNH ĐẠI DIỆN (AVATAR)
     *
     * QUY TRÌNH BẢO MẬT & XỬ LÝ PHÂN TÁN:
     * 1. Xác thực tồn tại: Đảm bảo user gọi API là hợp lệ, chưa bị khóa/xóa (trả 401/404 nếu lỗi).
     * 2. Rate Limiting (Chống phá hoại): Giới hạn N lần tải/giờ để ngăn hacker viết script spam
     *    làm cạn kiệt tài nguyên lưu trữ và băng thông Cloudinary của hệ thống (trả 429).
     * 3. Lọc dung lượng: Kích thước file tối đa đã bị Spring boot chặn từ cửa (trả 413).
     * 4. Xử lý ảnh (AvatarImageProcessor): Bắt buộc convert sang JPEG, cắt vuông, thu nhỏ.
     *    Bước này triệt tiêu hoàn toàn mã độc giấu trong file (nếu có) và tối ưu dung lượng (trả 400).
     *
     * CHIẾN LƯỢC LƯU TRỮ KHÔNG DÙNG TRANSACTION DÀI (Short Transaction):
     * 5. Đẩy lên Cloudinary: Gọi API qua mạng rủi ro cao (có thể mất vài giây). Nếu lỗi mạng -> báo 502,
     *    Lúc này DB chưa bị đụng chạm gì nên cực kỳ an toàn.
     * 6. Ghi Database & Tự dọn rác (Self-healing): Lưu URL vào DB bằng một giao dịch (transaction) cực ngắn chớp nhoáng.
     *    - RỦI RO BẤT ĐỒNG BỘ: Giả sử bước 5 lên Cloudinary thành công, nhưng bước 6 lưu DB sập.
     *      Hệ thống sẽ có một bức ảnh "rác" trên mây không ai trỏ tới.
     *    - CÁCH GIẢI QUYẾT: Dùng tên file cố định (VD: avatar_user_15). Lần tải sau, Cloudinary
     *      sẽ tự động GHI ĐÈ lên chính file rác đó. Tuyệt đối không sinh rác, không cần viết Cronjob dọn dẹp!
     */
    public User upload(Long userId, MultipartFile file) {
        profiles.getById(userId);
        rateLimiter.check("rl:avatar:user:" + userId, avatarPerHour, Duration.ofHours(1));

        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", "Không đọc được tệp tải lên");
        }
        byte[] jpeg = processor.toAvatarJpeg(raw);

        String url;
        try {
            url = storage.upload(imageName(userId), jpeg);
        } catch (ImageStorageException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AVATAR_UPLOAD_FAILED",
                    "Không tải được ảnh lên, vui lòng thử lại sau");
        }

        return profiles.setAvatarUrl(userId, url);
    }
    
    /**
     * XÓA ẢNH ĐẠI DIỆN. Chưa có ảnh thì không làm gì (kết quả vẫn là "không có ảnh"). Có ảnh thì XÓA TRÊN CLOUDINARY TRƯỚC
     * rồi mới xóa URL trong CSDL: nếu xóa ảnh lỗi thì báo 502 và hồ sơ giữ nguyên, người dùng thử lại được. Làm ngược lại
     * có thể để lại ảnh còn truy cập được công khai mà không ai biết tên để xóa.
     */
    public void remove(Long userId) {
        User user = profiles.getById(userId);
        if (user.getAvatarUrl() == null) {
            return;
        }
        try {
            storage.delete(imageName(userId));
        } catch (ImageStorageException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AVATAR_DELETE_FAILED",
                    "Không xóa được ảnh, vui lòng thử lại sau");
        }
        profiles.setAvatarUrl(userId, null);
        log.info("Đã xóa ảnh đại diện của người dùng {}", userId);
    }
}
