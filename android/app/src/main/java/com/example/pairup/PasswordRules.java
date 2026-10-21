package com.example.pairup;

/**
 * Điều kiện của mật khẩu mới, dùng chung cho luồng quên mật khẩu và đổi mật khẩu.
 */
final class PasswordRules {

    static final int MIN_LENGTH = 8;

    private PasswordRules() {
    }

    static boolean hasMinLength(String password) {
        return password.length() >= MIN_LENGTH;
    }

    static boolean hasUpperAndLowerCase(String password) {
        boolean hasUpper = false;
        boolean hasLower = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            }
            if (hasUpper && hasLower) {
                return true;
            }
        }
        return false;
    }

    static boolean hasDigit(String password) {
        for (int i = 0; i < password.length(); i++) {
            if (Character.isDigit(password.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    static boolean meetsAll(String password) {
        return hasMinLength(password)
                && hasUpperAndLowerCase(password)
                && hasDigit(password);
    }
}
