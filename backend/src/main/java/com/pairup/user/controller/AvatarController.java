package com.pairup.user.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.user.dto.UserResponse;
import com.pairup.user.service.AvatarService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "5. Ảnh đại diện",
        description = "Tải và xóa ảnh đại diện. Ảnh lưu trên Cloudinary, hồ sơ chỉ giữ đường dẫn (avatarUrl).")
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
    @Operation(summary = "Tải ảnh đại diện", description = """
            **Khi nào gọi:** người dùng chọn ảnh từ thư viện hoặc chụp ảnh để làm ảnh đại diện. Cần `Authorization: Bearer`.

            **Gửi:** `multipart/form-data` với **một phần tên đúng là `file`** chứa ảnh. Chỉ nhận **JPEG hoặc PNG**, tối đa **2 MB**,
            mỗi cạnh từ 64 đến 4096 điểm ảnh. Trong Swagger bấm Choose File rồi Execute để thử.

            **Lời khuyên cho Android:** nén ảnh từ `Bitmap` bằng `Bitmap.compress(JPEG, 85, ...)` trước khi gửi (nhỏ hơn 2 MB và
            đã xoay đúng chiều). Server không đọc cờ xoay EXIF nên gửi nguyên file máy ảnh có thể bị nằm ngang.

            **Server tự xử lý:** kiểm tra đây thật sự là ảnh (không tin đuôi tên file), cắt hình vuông ở giữa, thu về tối đa 512x512,
            xóa dữ liệu EXIF (có thể chứa vị trí GPS) rồi lưu lên Cloudinary.

            **Nhận:** hồ sơ đầy đủ với `avatarUrl` mới. Đường dẫn đổi sau mỗi lần tải nên app không bị dính ảnh cũ trong bộ nhớ đệm.
            Tải ảnh mới là thay ảnh cũ.

            **Giới hạn:** tối đa 10 lần tải mỗi giờ cho mỗi người.
            """)
    @ApiResponse(responseCode = "200", description = "Đã lưu ảnh. Trả hồ sơ có `avatarUrl` mới.")
    @ApiResponse(responseCode = "400", description = "`INVALID_IMAGE`: không phải ảnh JPEG/PNG hợp lệ, ảnh hỏng, quá nhỏ hoặc quá lớn về kích thước; hoặc thiếu phần `file`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "413", description = "`PAYLOAD_TOO_LARGE`: tệp quá 2 MB.")
    @ApiResponse(responseCode = "415", description = "Không gửi dạng `multipart/form-data`.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: tải quá 10 lần mỗi giờ.")
    @ApiResponse(responseCode = "502", description = "`AVATAR_UPLOAD_FAILED`: dịch vụ lưu ảnh lỗi. Ảnh cũ vẫn giữ nguyên, cho người dùng thử lại.")
    @ApiResponse(responseCode = "503", description = "`STORAGE_UNAVAILABLE`: máy chủ chưa bật chức năng tải ảnh.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse upload(@AuthenticationPrincipal AuthPrincipal principal,
                               @RequestPart("file") MultipartFile file) {
        return UserResponse.from(avatarService.upload(principal.userId(), file));
    }

    /** XÓA ẢNH. Trả 204. Chưa có ảnh cũng trả 204. Lỗi: 401, 502 AVATAR_DELETE_FAILED. */
    @Operation(summary = "Xóa ảnh đại diện", description = """
            **Khi nào gọi:** nút Xóa ảnh đại diện. Cần `Authorization: Bearer`, không cần gửi nội dung.

            **Kết quả:** `204`. `avatarUrl` của hồ sơ trở về `null`, app hiện ảnh mặc định. Chưa có ảnh mà gọi cũng trả `204`.
            """)
    @ApiResponse(responseCode = "204", description = "Đã xóa ảnh (hoặc vốn chưa có ảnh).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "502", description = "`AVATAR_DELETE_FAILED`: không xóa được ảnh trên dịch vụ lưu ảnh. Hồ sơ giữ nguyên, thử lại sau.")
    @ApiResponse(responseCode = "503", description = "`STORAGE_UNAVAILABLE`: máy chủ chưa bật chức năng tải ảnh.")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal AuthPrincipal principal) {
        avatarService.remove(principal.userId());
    }
}
