package com.pairup.user.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.user.dto.UserResponse;
import com.pairup.user.service.AvatarService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Ảnh đại diện của CHÍNH người đang đăng nhập (id luôn lấy từ access token, xem ProfileController).
 *
 * Đường dẫn               Mô tả
 * POST   /api/users/me/avatar   tải ảnh (multipart/form-data, phần tên "file", JPEG hoặc PNG, tối đa 2 MB)
 * DELETE /api/users/me/avatar   xóa ảnh đại diện
 *
 * Đường dẫn ảnh hiện ra ở trường "avatarUrl" của GET /api/users/me (null nếu chưa có). App tải ảnh trực tiếp từ
 * Cloudinary bằng đường dẫn đó, backend không phải phục vụ ảnh.
 */
@RestController
@RequestMapping("/api/users/me/avatar")
public class AvatarController {

    private final AvatarService avatarService;

    public AvatarController(AvatarService avatarService) {
        this.avatarService = avatarService;
    }

    /**
     * TẢI ẢNH. Luồng:
     * 1. Spring đọc form multipart, lấy phần "file". Quá 2 MB thì Spring chặn ngay, GlobalExceptionHandler trả 413.
     *    Thiếu phần "file" hoặc sai kiểu nội dung thì 400 / 415.
     * 2. AvatarService kiểm tra thật sự là ảnh (nhìn nội dung, không tin tên file), cắt vuông 512x512, mã hóa lại JPEG,
     *    gửi lên Cloudinary, ghi URL vào hồ sơ.
     * 3. Trả 200 và hồ sơ mới (có avatarUrl).
     * Lỗi: 400 INVALID_IMAGE (không phải ảnh hợp lệ), 401, 413 (quá lớn), 429 (tải quá nhiều), 502 AVATAR_UPLOAD_FAILED
     * (Cloudinary lỗi), 503 STORAGE_UNAVAILABLE (máy chủ chưa bật chức năng tải ảnh).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse upload(@AuthenticationPrincipal AuthPrincipal principal,
                               @RequestPart("file") MultipartFile file) {
        return UserResponse.from(avatarService.upload(principal.userId(), file));
    }

    /** XÓA ẢNH. Trả 204. Chưa có ảnh cũng trả 204. Lỗi: 401, 502 AVATAR_DELETE_FAILED. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal AuthPrincipal principal) {
        avatarService.remove(principal.userId());
    }
}
