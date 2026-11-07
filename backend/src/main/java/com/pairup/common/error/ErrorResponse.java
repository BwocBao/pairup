package com.pairup.common.error;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/**
 * Hình dạng JSON của MỌI lỗi trả về, để app chỉ cần đọc một định dạng. Ví dụ:
 *   {"code":"EMAIL_TAKEN","message":"Email đã được đăng ký","details":null}
 *   {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","details":{"password":"Mật khẩu tối thiểu..."}}
 *
 * - code   : mã lỗi ổn định để app xử lý.
 * - message: thông báo hiển thị cho người dùng.
 * - details: chỉ có khi sai dữ liệu nhập, là bản đồ "tên trường -> lý do sai" để app tô đỏ đúng ô nhập.
 */
@Schema(description = "Định dạng chung của MỌI lỗi. App dựa vào code để xử lý, hiện message cho người dùng.")
public record ErrorResponse(
        @Schema(description = "Mã lỗi ổn định để app xử lý (ví dụ VALIDATION_ERROR, EMAIL_TAKEN, INVALID_CREDENTIALS, TOO_MANY_REQUESTS).", example = "EMAIL_TAKEN")
        String code,
        @Schema(description = "Thông báo tiếng Việt, hiển thị được cho người dùng.", example = "Email đã được đăng ký")
        String message,
        @Schema(description = "Chỉ có khi code = VALIDATION_ERROR: bản đồ tên trường -> lý do sai, để tô đỏ đúng ô nhập. Còn lại là null.",
                example = "{\"password\": \"Mật khẩu tối thiểu 8 ký tự, có chữ hoa, chữ thường và chữ số\"}", nullable = true)
        Map<String, String> details) {

    /**
     * Mã và thông báo của lỗi hệ thống không lường trước (500). Để chung một chỗ vì có HAI nơi tạo ra lỗi này:
     * GlobalExceptionHandler (lỗi trong controller, service) và JwtAuthFilter (Redis chết lúc tra thu hồi token,
     * xảy ra ở bộ lọc nên không đi qua GlobalExceptionHandler).
     */
    public static final String INTERNAL_ERROR_CODE = "INTERNAL_ERROR";
    public static final String INTERNAL_ERROR_MESSAGE = "Lỗi hệ thống, vui lòng thử lại sau";

    /** Lỗi hệ thống chung, không lộ chi tiết nội bộ. */
    public static ErrorResponse internalError() {
        return new ErrorResponse(INTERNAL_ERROR_CODE, INTERNAL_ERROR_MESSAGE, null);
    }
}
