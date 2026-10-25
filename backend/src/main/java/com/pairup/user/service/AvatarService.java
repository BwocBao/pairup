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
 * Tải lên và xóa ảnh đại diện. Cố ý KHÔNG gắn @Transactional cho cả hàm: việc gửi ảnh lên Cloudinary là gọi mạng
 * (có thể mất vài giây), không được giữ kết nối CSDL mở suốt thời gian đó. Chỉ bước ghi URL vào CSDL (ProfileService.setAvatarUrl)
 * mới nằm trong giao dịch ngắn.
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
     * TẢI ẢNH ĐẠI DIỆN. Các bước:
     * 1. Lấy người dùng theo id từ token (tài khoản đã bị xóa thì 401).
     * 2. Giới hạn tần suất: mỗi người tối đa N lần tải mỗi giờ, để không ai dùng hết hạn mức Cloudinary của cả nhóm. Quá thì 429.
     * 3. Đọc nội dung file. Dung lượng tối đa đã bị Spring chặn từ trước (spring.servlet.multipart.max-file-size) và trả 413.
     * 4. AvatarImageProcessor kiểm tra đây thật sự là ảnh JPEG/PNG, cắt vuông, thu nhỏ, mã hóa lại JPEG. Sai thì 400 INVALID_IMAGE.
     * 5. Gửi lên ImageStorage (Cloudinary). Lỗi mạng hoặc Cloudinary từ chối thì 502, CSDL không đổi gì.
     * 6. Ghi URL mới vào hồ sơ trong một giao dịch ngắn rồi trả hồ sơ cập nhật.
     * Nếu bước 6 lỗi thì ảnh đã lên Cloudinary nhưng hồ sơ chưa trỏ tới; lần tải sau cùng tên nên ghi đè, không để rác.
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
