package com.pairup.report.triage;

/** Gọi ml-service lỗi (không nối được, quá hạn, mã trả về khác 200, nội dung trả về sai). Là lỗi TẠM THỜI: worker thử lại. */
public class MlException extends RuntimeException {

    public MlException(String message) {
        super(message);
    }

    public MlException(String message, Throwable cause) {
        super(message, cause);
    }
}
