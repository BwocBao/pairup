package com.pairup.common.error;

import com.pairup.common.log.RequestLogFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Mọi lỗi KHÔNG lường trước (Redis chết, lỗi lập trình...) trong controller/service: ghi log đầy đủ để
     * chúng ta xem, nhưng chỉ trả cho client một thông báo chung, không lộ chi tiết nội bộ.
     * (Lỗi xảy ra ở bộ lọc, trước controller, không qua đây. Riêng lỗi Redis ở JwtAuthFilter đã được bộ lọc tự
     * trả đúng định dạng này; lỗi lạ khác ở bộ lọc vẫn đi vào trang /error, xem SecurityConfig.)
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        // Lỗi của chính Spring đã mang sẵn mã trạng thái đúng (404 sai đường dẫn, 405 sai phương thức,
        // 415 sai kiểu dữ liệu...): giữ nguyên mã đó, không được đổi thành 500.
        if (e instanceof org.springframework.web.ErrorResponse framework) {
            var status = framework.getStatusCode();
            return ResponseEntity.status(status)
                    .body(new ErrorResponse("HTTP_" + status.value(), "Yêu cầu không hợp lệ", null));
        }
        log.error("Lỗi không xử lý được", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ErrorResponse.internalError());
    }

    /**
     * Tệp tải lên vượt giới hạn (spring.servlet.multipart.max-file-size): 413. Phải bắt riêng để có mã và thông báo
     * riêng cho app; nếu không sẽ rơi vào bộ bắt lỗi chung với mã chung chung.
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleTooLarge(Exception e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ErrorResponse("PAYLOAD_TOO_LARGE", "Tệp quá lớn, ảnh tối đa 2 MB", null));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException e, HttpServletRequest request) {
        // Lỗi nghiệp vụ (4xx) không ghi dòng log riêng; để RequestLogFilter ghi mã lỗi vào dòng nhật ký truy cập của yêu cầu này
        request.setAttribute(RequestLogFilter.ERROR_CODE_ATTRIBUTE, e.getCode());
        return ResponseEntity.status(e.getStatus())
                .body(new ErrorResponse(e.getCode(), e.getMessage(), null));
    }

    /**
     * Tham số trên đường dẫn sai kiểu (ví dụ /sessions/abc khi cần một UUID): 400, lỗi của người gọi.
     * Phải bắt riêng, nếu không bộ bắt lỗi chung bên dưới sẽ trả nhầm 500.
     */
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_ERROR", "Tham số trên đường dẫn không hợp lệ", null));
    }

    /** JSON gửi lên bị hỏng hoặc sai kiểu (ví dụ thiếu dấu ngoặc): 400, không phải lỗi của server. */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_ERROR", "Dữ liệu gửi lên không đọc được", null));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> details = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(f -> details.putIfAbsent(f.getField(), f.getDefaultMessage()));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_ERROR", "Dữ liệu không hợp lệ", details));
    }
}