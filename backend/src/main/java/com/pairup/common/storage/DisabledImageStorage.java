package com.pairup.common.storage;

import com.pairup.common.error.ApiException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * COMPONENT DỰ PHÒNG (Graceful Degradation)
 *
 * TÌNH HUỐNG LÀM VIỆC:
 * Khi team Dev tải code về chạy thử nhưng lười/chưa cài đặt cấu hình Cloudinary (API keys).
 *
 * THIẾT KẾ THÔNG MINH:
 * - Thay vì báo lỗi đỏ chót và KHÔNG CHO SERVER KHỞI ĐỘNG (Crash văng nát bét),
 *   Spring Boot sẽ tự động nạp class này vào nhờ @ConditionalOnProperty("mode=none").
 * - App vẫn chạy trơn tru 99% các chức năng khác. Chỉ riêng khi user bấm "Tải ảnh"
 *   thì nó mới văng lỗi 503 một cách lịch sự để nhắc nhở "Chưa bật chức năng này".
 */
@Component
@ConditionalOnProperty(prefix = "pairup.storage", name = "mode", havingValue = "none", matchIfMissing = true)
public class DisabledImageStorage implements ImageStorage {

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                "Chức năng tải ảnh chưa được bật trên máy chủ");
    }

    @Override
    public String upload(String name, byte[] jpeg) {
        throw unavailable();
    }

    @Override
    public void delete(String name) {
        throw unavailable();
    }
}
