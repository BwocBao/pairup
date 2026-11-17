package com.pairup.ai.llm.gemini;

import java.time.Duration;

/**
 * Cấu hình của lớp nối Gemini (đọc từ {@code pairup.ai.llm.gemini.*}, xem application.yaml). Mặc định theo số đo thật với gói miễn phí của Google AI Studio:
 * hạn mức mỗi MÔ HÌNH là 15 lượt/phút và 500 lượt/ngày, nên {@code rpm} và {@code dailyBudget} đặt thấp hơn một chút để không bao giờ chạm trần thật.
 *
 * @param apiKey khóa API, đọc từ biến môi trường GEMINI_API_KEY; KHÔNG bao giờ ghi log hoặc đưa vào thông báo lỗi
 * @param baseUrl địa chỉ gốc API (đổi được để trỏ vào máy chủ giả khi thử)
 * @param chatModel mô hình cho lời đáp hội thoại
 * @param correctionModel mô hình kiểm lỗi từng câu
 * @param assessModel mô hình nhận xét cuối buổi
 * @param fallbackModel mô hình dự phòng khi mô hình chính hết hạn mức, quá tải, quá hạn hoặc không còn (mỗi mô hình có hạn mức riêng nên dự phòng nhân đôi dung lượng); rỗng = không dự phòng
 * @param thinkingLevel mức "suy nghĩ" của mô hình (ví dụ minimal) để giảm độ trễ; rỗng = dùng mặc định của mô hình
 * @param rpm số lượt gọi tối đa mỗi phút MỖI MÔ HÌNH (bên ta tự giữ)
 * @param lowPriorityReserve số lượt trong {@code rpm} dành riêng cho việc ưu tiên cao (đáp lời, nhận xét): kiểm lỗi chỉ được dùng {@code rpm - lowPriorityReserve}
 * @param dailyBudget số lượt gọi tối đa mỗi ngày MỖI MÔ HÌNH (ngày tính theo giờ Thái Bình Dương, như Google)
 * @param rateWindow độ dài cửa sổ đếm {@code rpm} (60 giây; đổi để thử nhanh)
 * @param tutorMaxWords số từ tối đa gia sư được nói mỗi lượt (biến {@code {{max_words}}} của tutor.v1)
 */
public record GeminiSettings(
        String apiKey, String baseUrl,
        String chatModel, String correctionModel, String assessModel, String fallbackModel,
        String thinkingLevel,
        double chatTemperature, int chatMaxTokens, int correctionMaxTokens, int assessMaxTokens,
        Duration connectTimeout, Duration chatTimeout, Duration correctionTimeout, Duration assessTimeout,
        int rpm, int lowPriorityReserve, int dailyBudget, Duration rateWindow,
        Duration chatMaxWait, Duration lowMaxWait, int tutorMaxWords) {

    public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";

    /** Bộ giá trị mặc định (dùng trong test, và là giá trị gốc của application.yaml). */
    public static GeminiSettings defaults(String baseUrl, String apiKey) {
        return new GeminiSettings(apiKey, baseUrl,
                "gemini-3.5-flash-lite", "gemini-3.5-flash-lite", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite",
                "minimal",
                0.7, 200, 250, 800,
                Duration.ofSeconds(5), Duration.ofSeconds(25), Duration.ofSeconds(25), Duration.ofSeconds(40),
                12, 4, 450, Duration.ofSeconds(60),
                Duration.ofSeconds(8), Duration.ofSeconds(30), 40);
    }

    public GeminiSettings withRpm(int rpm, int lowPriorityReserve, Duration rateWindow) {
        return new GeminiSettings(apiKey, baseUrl, chatModel, correctionModel, assessModel, fallbackModel, thinkingLevel, chatTemperature, chatMaxTokens,
                correctionMaxTokens, assessMaxTokens, connectTimeout, chatTimeout, correctionTimeout, assessTimeout, rpm, lowPriorityReserve, dailyBudget,
                rateWindow, chatMaxWait, lowMaxWait, tutorMaxWords);
    }

    public GeminiSettings withDailyBudget(int dailyBudget) {
        return new GeminiSettings(apiKey, baseUrl, chatModel, correctionModel, assessModel, fallbackModel, thinkingLevel, chatTemperature, chatMaxTokens,
                correctionMaxTokens, assessMaxTokens, connectTimeout, chatTimeout, correctionTimeout, assessTimeout, rpm, lowPriorityReserve, dailyBudget,
                rateWindow, chatMaxWait, lowMaxWait, tutorMaxWords);
    }

    public GeminiSettings withModels(String chat, String correction, String assess, String fallback) {
        return new GeminiSettings(apiKey, baseUrl, chat, correction, assess, fallback, thinkingLevel, chatTemperature, chatMaxTokens,
                correctionMaxTokens, assessMaxTokens, connectTimeout, chatTimeout, correctionTimeout, assessTimeout, rpm, lowPriorityReserve, dailyBudget,
                rateWindow, chatMaxWait, lowMaxWait, tutorMaxWords);
    }

    public GeminiSettings withTimeouts(Duration chat, Duration correction, Duration assess, Duration maxWaitHigh, Duration maxWaitLow) {
        return new GeminiSettings(apiKey, baseUrl, chatModel, correctionModel, assessModel, fallbackModel, thinkingLevel, chatTemperature, chatMaxTokens,
                correctionMaxTokens, assessMaxTokens, connectTimeout, chat, correction, assess, rpm, lowPriorityReserve, dailyBudget,
                rateWindow, maxWaitHigh, maxWaitLow, tutorMaxWords);
    }

    public GeminiSettings withThinkingLevel(String level) {
        return new GeminiSettings(apiKey, baseUrl, chatModel, correctionModel, assessModel, fallbackModel, level, chatTemperature, chatMaxTokens,
                correctionMaxTokens, assessMaxTokens, connectTimeout, chatTimeout, correctionTimeout, assessTimeout, rpm, lowPriorityReserve, dailyBudget,
                rateWindow, chatMaxWait, lowMaxWait, tutorMaxWords);
    }

    /** Không để khóa lọt vào log nếu ai đó in cả đối tượng cấu hình. */
    @Override
    public String toString() {
        return "GeminiSettings[baseUrl=" + baseUrl + ", chatModel=" + chatModel + ", correctionModel=" + correctionModel + ", assessModel=" + assessModel
                + ", fallbackModel=" + fallbackModel + ", rpm=" + rpm + ", dailyBudget=" + dailyBudget + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "(trống)" : "***") + "]";
    }
}
