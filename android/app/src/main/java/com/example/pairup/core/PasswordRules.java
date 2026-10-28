package com.example.pairup.core;

/**
 * Điều kiện của mật khẩu mới, dùng chung cho luồng quên mật khẩu và đổi mật khẩu.
 */
public final class PasswordRules {

    public static final int MIN_LENGTH = 8;

    private PasswordRules() {
    }

    public static boolean hasMinLength(String password) {
        return password.length() >= MIN_LENGTH;
    }

    public static boolean hasUpperAndLowerCase(String password) {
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

    public static boolean hasDigit(String password) {
        for (int i = 0; i < password.length(); i++) {
            if (Character.isDigit(password.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    public static boolean meetsAll(String password) {
        return hasMinLength(password)
                && hasUpperAndLowerCase(password)
                && hasDigit(password);
    }
}
