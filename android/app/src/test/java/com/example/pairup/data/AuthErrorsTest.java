package com.example.pairup.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.ApiError;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

/** Mã lỗi ổn định của server → câu tiếng Việt hiển thị cho người dùng. */
public class AuthErrorsTest {

    private static ApiError error(String code, String message) {
        ApiError e = new ApiError();
        e.code = code;
        e.message = message;
        return e;
    }

    @Test
    public void knownCodesHaveVietnameseMessages() {
        assertEquals("Email hoặc mật khẩu không đúng.", AuthErrors.messageFor(error("INVALID_CREDENTIALS", "x"), 401));
        assertEquals("Mật khẩu hiện tại không đúng.", AuthErrors.messageFor(error("INVALID_CURRENT_PASSWORD", "x"), 400));
        assertEquals("Mã xác nhận không đúng hoặc đã hết hạn.", AuthErrors.messageFor(error("INVALID_CODE", "x"), 400));
        assertEquals("Tài khoản này đã bị khóa.", AuthErrors.messageFor(error("ACCOUNT_BANNED", "x"), 403));
        assertTrue(AuthErrors.messageFor(error("EMAIL_TAKEN", "x"), 409).startsWith("Email này đã được đăng ký"));
        assertTrue(AuthErrors.messageFor(error("TOO_MANY_REQUESTS", "x"), 429).contains("quá nhanh"));
    }

    /** Lỗi khi sửa, thu hồi tin, gửi ảnh trong chat: mỗi mã có câu riêng, đủ ngắn để toast không bị cắt. */
    @Test
    public void chatEditDeleteAndImageCodesHaveShortVietnameseMessages() {
        assertEquals("Chỉ sửa được tin trong 15 phút sau khi gửi.", AuthErrors.messageFor(error("EDIT_WINDOW_PASSED", "x"), 409));
        assertEquals("Chỉ sửa được tin chữ, không sửa được ảnh.", AuthErrors.messageFor(error("NOT_EDITABLE", "x"), 409));
        assertEquals("Tin này đã được thu hồi.", AuthErrors.messageFor(error("MESSAGE_DELETED", "x"), 409));
        assertEquals("Chỉ sửa hoặc thu hồi được tin của chính bạn.", AuthErrors.messageFor(error("NOT_SENDER", "x"), 403));
        assertEquals("Chưa thu hồi được tin. Vui lòng thử lại.", AuthErrors.messageFor(error("MESSAGE_DELETE_FAILED", "x"), 502));
        assertEquals("Bạn không thể làm việc này khi đang chặn nhau.", AuthErrors.messageFor(error("BLOCKED", "x"), 403));
        for (String code : new String[] {"EDIT_WINDOW_PASSED", "NOT_EDITABLE", "MESSAGE_DELETED", "NOT_SENDER", "MESSAGE_DELETE_FAILED", "BLOCKED",
                "IMAGE_UPLOAD_FAILED", "INVALID_IMAGE", "STORAGE_UNAVAILABLE"}) {
            String message = AuthErrors.messageFor(error(code, "x"), 400);
            assertTrue(code + " dài " + message.length() + " ký tự, dễ bị cắt", message.length() <= 80);
        }
    }

    @Test
    public void unverifiedEmailMessageTellsUserWhatToDo() {
        String message = AuthErrors.messageFor(error(AuthErrors.EMAIL_NOT_VERIFIED, "x"), 403);

        assertTrue(message.contains("chưa xác nhận"));
        assertTrue(message.contains("đăng ký lại"));
        // Toast chỉ hiện được khoảng 2 dòng: câu dài hơn bị cắt "…" ở cuối (từng xảy ra với câu 92 ký tự)
        assertTrue("câu dài " + message.length() + " ký tự, dễ bị cắt", message.length() <= 80);
    }

    @Test
    public void validationErrorShowsFirstFieldDetail() {
        ApiError e = error("VALIDATION_ERROR", "x");
        Map<String, String> details = new LinkedHashMap<>();
        details.put("newPassword", "Mật khẩu phải có ít nhất 8 ký tự");
        details.put("email", "Email không hợp lệ");
        e.details = details;

        assertEquals("Mật khẩu phải có ít nhất 8 ký tự", AuthErrors.messageFor(e, 400));
    }

    @Test
    public void validationErrorWithoutDetailFallsBack() {
        // câu chung của khung kiểm tra dữ liệu, hoặc rỗng: dùng câu của app
        assertEquals("Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.", AuthErrors.messageFor(error("VALIDATION_ERROR", "Dữ liệu không hợp lệ"), 400));
        assertEquals("Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.", AuthErrors.messageFor(error("VALIDATION_ERROR", "  "), 400));
        ApiError noMessage = new ApiError();
        noMessage.code = "VALIDATION_ERROR";
        assertEquals("Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.", AuthErrors.messageFor(noMessage, 400));
    }

    @Test
    public void businessValidationErrorShowsTheServersOwnSentence() {
        // đặt mật khẩu trùng mật khẩu cũ (Đổi mật khẩu và Quên mật khẩu): server có câu riêng, không gắn với trường nào
        ApiError e = error("VALIDATION_ERROR", "Mật khẩu mới phải khác mật khẩu cũ");

        assertEquals("Mật khẩu mới phải khác mật khẩu cũ", AuthErrors.messageFor(e, 400));
    }

    @Test
    public void unknownCodeUsesServerMessageThenHttpCode() {
        assertEquals("Câu của server", AuthErrors.messageFor(error("SOMETHING_NEW", "Câu của server"), 400));
        assertEquals("Đã xảy ra lỗi (HTTP 500). Vui lòng thử lại.", AuthErrors.messageFor(error("SOMETHING_NEW", "  "), 500));
        assertEquals("Đã xảy ra lỗi (HTTP 502). Vui lòng thử lại.", AuthErrors.messageFor(new ApiError(), 502));
        assertEquals("Đã xảy ra lỗi (HTTP 500). Vui lòng thử lại.", AuthErrors.messageFor(null, 500));
    }
}
