package com.example.pairup.data;

import com.example.pairup.network.ApiModels.ApiError;
import java.util.Map;

/**
 * Đổi mã lỗi ổn định của server (trường {@code code} trong ErrorResponse) thành câu tiếng Việt hiển thị cho người dùng.
 * Dựa vào {@code code} chứ không dựa vào {@code message} của server vì câu chữ đó có thể đổi.
 */
public final class AuthErrors {

    /** Chưa xác nhận email: đăng nhập bị từ chối (403). */
    public static final String EMAIL_NOT_VERIFIED = "EMAIL_NOT_VERIFIED";

    /** Câu chung server trả khi kiểm tra dữ liệu thất bại (kèm {@code details} từng trường). */
    private static final String GENERIC_VALIDATION_MESSAGE = "Dữ liệu không hợp lệ";

    private AuthErrors() {
    }

    public static String messageFor(ApiError error, int httpCode) {
        String code = error != null && error.code != null ? error.code : "";
        switch (code) {
            case "EMAIL_TAKEN":
                return "Email này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác.";
            case "INVALID_CODE":
                return "Mã xác nhận không đúng hoặc đã hết hạn.";
            case "INVALID_CREDENTIALS":
                return "Email hoặc mật khẩu không đúng.";
            case EMAIL_NOT_VERIFIED:
                return "Email chưa xác nhận. Hãy đăng ký lại bằng email này để nhận mã mới.";
            case "ACCOUNT_BANNED":
                return "Tài khoản này đã bị khóa.";
            case "INVALID_CURRENT_PASSWORD":
                return "Mật khẩu hiện tại không đúng.";
            case "TOO_MANY_REQUESTS":
                return "Bạn thao tác quá nhanh. Vui lòng thử lại sau ít phút.";
            case "ALREADY_REPORTED":
                return "Bạn đã báo cáo người này rồi.";
            case "INVALID_IMAGE":
                return "Ảnh không hợp lệ. Hãy chọn ảnh JPEG hoặc PNG khác.";
            case "PAYLOAD_TOO_LARGE":
                return "Ảnh quá lớn. Hãy chọn ảnh nhỏ hơn 2 MB.";
            case "SCREENSHOT_UPLOAD_FAILED":
            case "IMAGE_UPLOAD_FAILED":
                return "Không tải được ảnh lên. Vui lòng thử lại sau.";
            case "STORAGE_UNAVAILABLE":
                return "Máy chủ chưa bật chức năng gửi ảnh.";
            case "EDIT_WINDOW_PASSED":
                return "Chỉ sửa được tin trong 15 phút sau khi gửi.";
            case "NOT_EDITABLE":
                return "Chỉ sửa được tin chữ, không sửa được ảnh.";
            case "MESSAGE_DELETED":
                return "Tin này đã được thu hồi.";
            case "NOT_SENDER":
                return "Chỉ sửa hoặc thu hồi được tin của chính bạn.";
            case "MESSAGE_DELETE_FAILED":
                return "Chưa thu hồi được tin. Vui lòng thử lại.";
            case "BLOCKED":
                return "Bạn không thể làm việc này khi đang chặn nhau.";
            case "ALREADY_IN_CALL":
                return "Bạn đang trong một cuộc gọi hoặc buổi luyện khác.";
            case "CALL_NOT_CONFIGURED":
                return "Máy chủ chưa bật gọi video.";
            case "SESSION_NOT_FOUND":
                return "Buổi luyện không còn nữa.";
            case "SESSION_NOT_ENDED":
                return "Buổi luyện chưa kết thúc.";
            case "VALIDATION_ERROR": {
                String detail = firstDetailOr(error, null);
                if (detail != null) {
                    return detail;
                }
                // Lỗi nghiệp vụ do server tự đặt, không gắn với trường nào (ví dụ "Mật khẩu mới phải khác mật khẩu cũ"): có câu riêng thì hiện câu đó;
                // câu chung "Dữ liệu không hợp lệ" của khung kiểm tra dữ liệu thì dùng câu của app.
                String message = error == null || error.message == null ? "" : error.message.trim();
                if (!message.isEmpty() && !GENERIC_VALIDATION_MESSAGE.equals(message)) {
                    return message;
                }
                return "Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.";
            }
            default:
                if (error != null && error.message != null && !error.message.trim().isEmpty()) {
                    return error.message;
                }
                return "Đã xảy ra lỗi (HTTP " + httpCode + "). Vui lòng thử lại.";
        }
    }

    private static String firstDetailOr(ApiError error, String fallback) {
        Map<String, String> details = error == null ? null : error.details;
        if (details != null) {
            for (String detail : details.values()) {
                if (detail != null && !detail.trim().isEmpty()) {
                    return detail;
                }
            }
        }
        return fallback;
    }
}
