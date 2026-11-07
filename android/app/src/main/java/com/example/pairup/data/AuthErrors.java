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
                return "Email chưa được xác nhận. Hãy đăng ký lại bằng email này để nhận mã xác nhận mới.";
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
            case "VALIDATION_ERROR":
                return firstDetailOr(error, "Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.");
            default:
                if (error != null && error.message != null && !error.message.trim().isEmpty()) {
                    return error.message;
                }
                return "Đã xảy ra lỗi (HTTP " + httpCode + "). Vui lòng thử lại.";
        }
    }

    private static String firstDetailOr(ApiError error, String fallback) {
        Map<String, String> details = error.details;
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
