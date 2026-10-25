package com.pairup.common.storage;

import com.pairup.common.error.ApiException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Dùng khi CHƯA cấu hình nơi lưu ảnh (pairup.storage.mode = none, là mặc định). App vẫn khởi động và chạy bình
 * thường; chỉ riêng chức năng tải ảnh trả 503 để người dùng và lập trình viên biết là chưa bật.
 * Muốn bật: đặt STORAGE_MODE=cloudinary cùng ba biến CLOUDINARY_* (xem application.yaml).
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
