package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Dữ liệu client gửi lên khi ĐĂNG KÝ (JSON). Là "record" nên bất biến (không sửa được sau khi tạo).
 *
 * Các chú thích @NotBlank, @Email, @Size, @Pattern là QUY TẮC KIỂM TRA. Controller đánh dấu @Valid; Spring
 * chạy các quy tắc này trước khi vào hàm. Sai thì ném MethodArgumentNotValidException, và
 * GlobalExceptionHandler trả 400 kèm danh sách trường sai (details).
 * Đây chỉ là lớp kiểm tra HÌNH THỨC; kiểm tra nghiệp vụ nằm ở service: email trùng ở AuthService, còn mục tiêu
 * và số phút hợp lệ do ProfileRules (user/service) kiểm tra, AuthService gọi khi đăng ký.
 */
public record RegisterRequest(

        // @NotBlank: không null, không rỗng, không toàn khoảng trắng. @Email: đúng dạng email. @Size: tối đa 255.
        @NotBlank @Email @Size(max = 255)
        @Schema(description = "Email đăng ký. Không phân biệt hoa thường.", example = "an.nguyen@gmail.com")
        String email,

        /*
         * Biểu thức chính quy (regex) của mật khẩu:
         *   ^                    bắt đầu chuỗi
         *   (?=.*[a-z])          phải có ít nhất 1 chữ thường
         *   (?=.*[A-Z])          phải có ít nhất 1 chữ hoa
         *   (?=.*\d)             phải có ít nhất 1 chữ số
         *   .{8,72}              độ dài 8 đến 72 ký tự
         *   $                    hết chuỗi
         * Vì sao tối đa 72: BCrypt chỉ đọc 72 byte đầu, mật khẩu dài hơn thì phần sau bị bỏ qua.
         * Dấu "\\d" viết hai gạch vì trong chuỗi Java, "\\" mới là một dấu gạch ngược thật.
         */
        @NotBlank
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,72}$",
                message = "Mật khẩu tối thiểu 8 ký tự, có chữ hoa, chữ thường và chữ số")
        @Schema(description = "Mật khẩu, 8 đến 72 ký tự, có ít nhất một chữ hoa, một chữ thường và một chữ số.", example = "Abcd1234")
        String password,

        @NotBlank @Size(max = 50)
        @Schema(description = "Tên hiển thị, tối đa 50 ký tự.", example = "Nguyễn An")
        String displayName,

        // Trình độ KHỞI ĐẦU chỉ nhận 3 giá trị tương ứng 3 lựa chọn ở màn đăng ký (mới bắt đầu / trung bình / giỏi).
        @NotBlank
        @Pattern(regexp = "A1|B1|C1", message = "Trình độ khởi đầu phải là A1, B1 hoặc C1")
        @Schema(description = "Trình độ khởi đầu, chỉ nhận A1 (mới bắt đầu), B1 (trung bình) hoặc C1 (giỏi). Sau này hệ thống tự nâng.", example = "B1", allowableValues = {"A1", "B1", "C1"})
        String level,

        // Tùy chọn. "List<@NotBlank String>" nghĩa là TỪNG PHẦN TỬ cũng không được rỗng/null (chặn goals:[null]).
        // Các giá trị hợp lệ (DAILY, TRAVEL, WORK, EXAM, FUN) được ProfileRules kiểm tra (AuthService gọi).
        @Schema(description = "Mục tiêu học (tùy chọn, chọn nhiều): DAILY, TRAVEL, WORK, EXAM, FUN.", example = "[\"TRAVEL\", \"WORK\"]")
        List<@NotBlank String> goals,

        // Tùy chọn (Integer, không phải int, để cho phép null = dùng mặc định 10). Chỉ nhận 5, 10, 15, 30.
        @Schema(description = "Số phút luyện mỗi ngày (tùy chọn): 5, 10, 15 hoặc 30. Không gửi thì mặc định 10.", example = "15", allowableValues = {"5", "10", "15", "30"})
        Integer dailyGoalMinutes) {
}
