package com.pairup.report.triage;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/**
 * Gộp kết quả chấm TỪNG TIN thành kết luận cho cả báo cáo (ai_label, ai_score, ai_reason). Hàm thuần, không đụng CSDL hay mạng.
 *
 * <ul>
 *   <li>{@code ai_score} = điểm CAO NHẤT trong các tin của người bị báo cáo (một tin độc hại là đủ đáng xem, không pha loãng bằng tin lành).</li>
 *   <li>{@code ai_label} = TOXIC nếu có ít nhất một tin TOXIC, ngược lại OK.</li>
 *   <li>{@code ai_reason}: một câu tiếng Việt cho admin (số tin vượt ngưỡng, điểm cao nhất, ngôn ngữ), KHÔNG chép nội dung tin vào lý do.</li>
 *   <li>{@code ai_messages_scored} và {@code ai_messages_toxic}: số tin đã chấm và số tin bị coi là độc hại (cho "tỉ lệ tin độc hại" ở trang Tổng quan của admin).</li>
 * </ul>
 */
record TriageVerdict(String label, BigDecimal score, String reason, int scored, int toxic) {

    private static final Locale VI = Locale.forLanguageTag("vi");

    /** Người bị báo cáo không có tin chữ nào để chấm: không có kết luận (ai_status = NONE, điểm trống). */
    static String noMessagesReason() {
        return "Người bị báo cáo chưa gửi tin chữ nào trong đoạn chat được xét nên chưa chấm được.";
    }

    /** {@code perMessage}: kết quả tốt nhất (điểm cao nhất) của từng tin được chấm; không được rỗng. */
    static TriageVerdict of(List<MlClient.Result> perMessage, String modelVersion) {
        if (perMessage.isEmpty()) {
            throw new IllegalArgumentException("Không có tin nào để kết luận");
        }
        double max = perMessage.stream().mapToDouble(MlClient.Result::score).max().orElse(0);
        long toxic = perMessage.stream().filter(MlClient.Result::toxic).count();
        long vi = perMessage.stream().filter(r -> r.toxic() && "vi".equals(r.language())).count();
        long en = toxic - vi;
        BigDecimal score = BigDecimal.valueOf(max).setScale(3, RoundingMode.HALF_UP);
        String version = modelVersion == null || modelVersion.isBlank() ? "" : " [" + modelVersion + "]";
        if (toxic > 0) {
            return new TriageVerdict("TOXIC", score, String.format(VI,
                    "Mô hình thấy %d/%d tin của người bị báo cáo có dấu hiệu độc hại (điểm cao nhất %.2f; tiếng Anh %d, tiếng Việt %d). Chỉ là gợi ý, admin quyết định.%s",
                    toxic, perMessage.size(), score.doubleValue(), en, vi, version), perMessage.size(), (int) toxic);
        }
        return new TriageVerdict("OK", score, String.format(VI,
                "Không tin nào của người bị báo cáo vượt ngưỡng (đã chấm %d tin, điểm cao nhất %.2f). Chỉ là gợi ý, mô hình có thể bỏ sót.%s",
                perMessage.size(), score.doubleValue(), version), perMessage.size(), 0);
    }
}
