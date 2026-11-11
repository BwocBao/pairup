package com.pairup.common.log;

/** Che bớt dữ liệu cá nhân trước khi ghi log. */
public final class LogMask {

    private LogMask() {
    }

    /** "nguyenvan@gmail.com" thành "ng***@gmail.com": đủ để điều tra lỗi mà không lộ cả địa chỉ trong log. null thì trả "***". */
    public static String email(String email) {
        if (email == null) {
            return "***";
        }
        int at = email.indexOf('@');
        if (at < 2) {
            return "***" + email.substring(Math.max(at, 0));
        }
        return email.substring(0, 2) + "***" + email.substring(at);
    }
}
