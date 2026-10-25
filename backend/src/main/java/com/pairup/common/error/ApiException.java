package com.pairup.common.error;

import org.springframework.http.HttpStatus;

/**
 * Lỗi nghiệp vụ mà TA CHỦ ĐỘNG ném (ví dụ email trùng, sai mật khẩu, token không hợp lệ).
 * Ở bất kỳ tầng nào cũng có thể "throw new ApiException(...)"; GlobalExceptionHandler bắt lại và biến
 * thành phản hồi JSON có đúng mã HTTP.
 *
 * - status : mã HTTP trả về (400, 401, 403, 409...).
 * - code   : mã lỗi dạng chữ ổn định (EMAIL_TAKEN, INVALID_CREDENTIALS...). App Android dựa vào ĐÂY để xử lý
 *            (hiện thông báo riêng), không dựa vào "message" vì message có thể đổi câu chữ.
 * - message: câu thông báo cho người dùng đọc.
 *
 * Kế thừa RuntimeException (lỗi không bắt buộc khai báo) để không phải ghi "throws" khắp nơi.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
