package com.pairup.ai.llm.gemini;

/**
 * Lỗi khi gọi Gemini. {@link #kind()} cho biết nên làm gì tiếp: các loại mà {@link #fallbackHelps()} là true thì đổi sang mô hình dự phòng có thể giúp
 * (mỗi mô hình có hạn mức riêng); còn lại (khóa sai, yêu cầu sai) đổi mô hình không giúp gì. Thông báo lỗi đã được lọc khóa API.
 */
public class GeminiException extends RuntimeException {

    public enum Kind {
        /** Vượt số lượt mỗi phút (của Google hoặc của bộ giới hạn bên ta). */
        RATE_LIMITED,
        /** Hết số lượt trong ngày (ngân sách của ta hoặc 429 theo ngày của Google). */
        DAILY_EXHAUSTED,
        /** Máy chủ Google quá tải hoặc lỗi tạm (5xx). */
        OVERLOADED,
        /** Quá hạn chờ phản hồi. */
        TIMEOUT,
        /** Lỗi mạng (không nối được, bị ngắt). */
        NETWORK,
        /** Mô hình không còn hoặc không có (404). */
        MODEL_UNAVAILABLE,
        /** Google từ chối yêu cầu: khóa sai, dự án chưa đủ điều kiện, yêu cầu sai (400, 401, 403). Thử lại hay đổi mô hình đều vô ích. */
        REJECTED,
        /** Phản hồi không đọc được. */
        BAD_RESPONSE
    }

    private final Kind kind;
    private final int status;

    public GeminiException(Kind kind, int status, String message) {
        super(message);
        this.kind = kind;
        this.status = status;
    }

    public GeminiException(Kind kind, int status, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.status = status;
    }

    public Kind kind() {
        return kind;
    }

    /** Mã HTTP của Google, hoặc 0 nếu lỗi xảy ra trước khi có phản hồi. */
    public int status() {
        return status;
    }

    /** Đổi sang mô hình dự phòng có thể giúp. */
    public boolean fallbackHelps() {
        return switch (kind) {
            case RATE_LIMITED, DAILY_EXHAUSTED, OVERLOADED, TIMEOUT, NETWORK, MODEL_UNAVAILABLE -> true;
            case REJECTED, BAD_RESPONSE -> false;
        };
    }
}
