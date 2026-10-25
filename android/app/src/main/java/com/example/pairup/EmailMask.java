package com.example.pairup;

/**
 * Tiện ích che email trước khi hiển thị cho người dùng.
 *
 * <p>Ví dụ: "nhom5@pairup.vn" -> "*****@pairup.vn". Dùng chung cho màn nhập mã xác nhận
 * của luồng quên mật khẩu và luồng đăng ký.</p>
 */
final class EmailMask {

    private EmailMask() {
    }

    static String mask(String email) {
        if (email == null) {
            return "";
        }
        int atIndex = email.indexOf('@');
        if (atIndex <= 0) {
            return email;
        }
        StringBuilder masked = new StringBuilder();
        for (int i = 0; i < atIndex; i++) {
            masked.append('*');
        }
        return masked.append(email.substring(atIndex)).toString();
    }
}
