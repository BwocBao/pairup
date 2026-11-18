package com.pairup.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Theo dõi gia sư AI trong N ngày gần nhất (tính từ 00:00 giờ Việt Nam của ngày đầu khoảng). Mọi tỉ lệ là số từ 0 đến 1, {@code null} khi chưa có mẫu để tính;
 * thời gian tính bằng mili giây, {@code null} khi chưa có mẫu.
 */
public record AdminAiMetricsResponse(
        @Schema(description = "Số ngày gần nhất được tính, cả hôm nay.", example = "7")
        int days,
        @Schema(description = "Các buổi luyện với gia sư AI bắt đầu trong khoảng (kể cả buổi người dùng đã xóa mềm).")
        Sessions sessions,
        @Schema(description = "Lời đáp của gia sư (mỗi lượt nói người học một lời đáp): số lượng, lỗi, độ trễ, token.")
        Replies replies,
        @Schema(description = "Việc kiểm lỗi ngữ pháp từng câu (JSON). `failed` = AI trả sai định dạng hai lần hoặc lỗi hệ thống hết lần thử. "
                + "Câu dưới 3 từ không gọi AI nhưng vẫn tính vào `done`, nên `failRate` thấp hơn thực tế một chút.")
        Checks corrections,
        @Schema(description = "Nhận xét cuối buổi (JSON). `failRate` = `failed` chia cho (`ok` + `failed`): trong các buổi đủ dữ liệu để chấm.")
        Feedbacks feedbacks,
        @Schema(description = "Gợi ý \"tôi nên nói gì\" (hint.v1): số lượt gọi mô hình, kết quả, độ trễ. Lấy từ nhật ký gọi mô hình (`ai_call_log`), chỉ có từ khi nhật ký này tồn tại (migration V27).")
        CallStats hints,
        @Schema(description = "Bộ nhớ gia sư (memory.v1, việc nền sau mỗi buổi có điểm): số lượt gọi mô hình, kết quả, độ trễ. Cùng nguồn với `hints`.")
        CallStats memory,
        @Schema(description = "Lời đáp theo nhà cung cấp và mô hình đã trả lời (nhiều nhất trước). Mô hình dự phòng xuất hiện ở đây khi mô hình chính hết hạn mức hoặc lỗi.")
        List<ModelUsage> models,
        @Schema(description = "Lời đáp theo phiên bản lời dặn (`tutor.v1`...), để so sánh các phiên bản lời dặn.")
        List<VersionUsage> promptVersions,
        @Schema(description = "Mức dùng hạn mức HÔM NAY (giờ Việt Nam cho buổi luyện, giờ Thái Bình Dương cho lượt gọi mô hình).")
        Quota quota) {

    /** Buổi luyện. {@code avgTurns} là số lượt nói trung bình của các buổi đã đóng (không tính buổi đang chạy), null nếu chưa có. */
    public record Sessions(
            @Schema(description = "Tổng số buổi bắt đầu trong khoảng.", example = "120") long total,
            @Schema(description = "Số buổi đang chạy.", example = "2") long active,
            @Schema(description = "Số buổi người dùng đã kết thúc.", example = "100") long ended,
            @Schema(description = "Số buổi server tự đóng vì bỏ quên (hoặc tài khoản bị khóa).", example = "18") long abandoned,
            @Schema(description = "Số buổi là TIẾP TỤC của buổi cũ (`POST /api/ai/sessions/{id}/resume`).", example = "9") long resumed,
            @Schema(description = "Số người học khác nhau.", example = "34") long learners,
            @Schema(description = "Số lượt nói trung bình của các buổi đã đóng.", nullable = true, example = "9.4") Double avgTurns) {
    }

    /** Thời gian (mili giây): trung bình, trung vị (p50) và p95 (95% lượt không chậm hơn mức này). */
    public record Latency(
            @Schema(description = "Trung bình.", nullable = true, example = "1450.5") Double avg,
            @Schema(description = "Trung vị.", nullable = true, example = "1200.0") Double p50,
            @Schema(description = "95% lượt không chậm hơn mức này.", nullable = true, example = "3100.0") Double p95) {
    }

    /** Lời đáp của gia sư. */
    public record Replies(
            @Schema(description = "Số lời đáp thành công (kể cả lời đáp dở dang khi luồng đứt sau khi đã phát câu).", example = "900") long done,
            @Schema(description = "Số lượt gia sư không đáp được sau khi đã thử lại.", example = "6") long failed,
            @Schema(description = "Số lượt người học bấm Ngắt trước khi gia sư đáp xong.", example = "12") long cancelled,
            @Schema(description = "Tỉ lệ lỗi = `failed` chia cho (`done` + `failed`) (lượt bị ngắt không tính).", nullable = true, example = "0.007") Double errorRate,
            @Schema(description = "Độ trễ cả lời đáp (mili giây) của các lời đáp thành công.") Latency latencyMs,
            @Schema(description = "TTFT: thời gian tới đoạn chữ đầu tiên (mili giây). Với truyền luồng đó là lúc câu đầu có thể tới tai người học.") Latency ttftMs,
            @Schema(description = "Tổng token đưa vào mô hình (lời dặn, lịch sử, câu nói).", example = "540000") long tokensIn,
            @Schema(description = "Tổng token mô hình sinh ra.", example = "26000") long tokensOut,
            @Schema(description = "Tốc độ sinh trung bình (token mỗi giây, tính cả thời gian chờ).", nullable = true, example = "28.4") Double avgTokensPerSecond) {
    }

    /** Kiểm lỗi từng câu. */
    public record Checks(
            @Schema(description = "Số câu kiểm lỗi xong.", example = "880") long done,
            @Schema(description = "Số câu kiểm lỗi hỏng (không có thẻ, không trừ điểm).", example = "4") long failed,
            @Schema(description = "Số câu còn chờ kiểm.", example = "1") long pending,
            @Schema(description = "`failed` chia cho (`done` + `failed`).", nullable = true, example = "0.005") Double failRate) {
    }

    /** Nhận xét cuối buổi. */
    public record Feedbacks(
            @Schema(description = "Số nhận xét có điểm.", example = "80") long ok,
            @Schema(description = "Số buổi chưa đủ dữ liệu để chấm (ít lượt, ít từ, hoặc AI cho rằng quá ít nội dung).", example = "12") long insufficient,
            @Schema(description = "Số buổi chưa chấm được (AI lỗi hoặc trả sai định dạng).", example = "1") long failed,
            @Schema(description = "`failed` chia cho (`ok` + `failed`).", nullable = true, example = "0.012") Double failRate) {
    }

    /**
     * Số đo của một việc gọi mô hình không lưu số đo ở nơi khác. Mỗi LƯỢT GỌI mô hình một dòng nhật ký (gợi ý thử lại một lần khi sai định dạng thì tính hai lượt).
     * {@code failRate} = ({@code invalid} + {@code error}) chia cho {@code calls}.
     */
    public record CallStats(
            @Schema(description = "Số lượt gọi mô hình (`ok` + `invalid` + `error`).", example = "240") long calls,
            @Schema(description = "Số lượt AI trả đúng định dạng.", example = "228") long ok,
            @Schema(description = "Số lượt AI trả sai định dạng (bị từ chối, gợi ý thì gọi lại một lần, bộ nhớ thì giữ bản cũ).", example = "7") long invalid,
            @Schema(description = "Số lượt mô hình lỗi, hết hạn mức hoặc quá hạn.", example = "5") long error,
            @Schema(description = "Chỉ có với gợi ý: số lần người học xin gợi ý khi buổi đã hết lượt dùng AI (trả mẫu câu của kịch bản, không gọi mô hình). Bộ nhớ luôn là 0.", example = "31") long limited,
            @Schema(description = "(`invalid` + `error`) chia cho `calls`; null khi chưa có lượt nào.", nullable = true, example = "0.05") Double failRate,
            @Schema(description = "Độ trễ (mili giây) của các lượt mô hình có trả lời (`ok` và `invalid`; lượt lỗi không tính vì có thể là chờ quá hạn).") Latency latencyMs) {
    }

    /** Một nhà cung cấp và mô hình. */
    public record ModelUsage(
            @Schema(description = "`FREE_API` (Gemini), `OLLAMA` hoặc `FAKE` (bản thử).", example = "FREE_API") String provider,
            @Schema(description = "Tên mô hình.", example = "gemini-3.5-flash-lite") String model,
            @Schema(description = "Số lời đáp thành công do mô hình này trả.", example = "880") long replies,
            @Schema(description = "Độ trễ trung bình (mili giây).", nullable = true, example = "1400.0") Double avgLatencyMs,
            @Schema(description = "TTFT trung bình (mili giây).", nullable = true, example = "800.0") Double avgTtftMs) {
    }

    /** Một phiên bản lời dặn. */
    public record VersionUsage(
            @Schema(description = "Phiên bản lời dặn.", example = "tutor.v1") String version,
            @Schema(description = "Số lời đáp thành công dùng phiên bản này.", example = "900") long replies) {
    }

    /** Mức dùng hạn mức hôm nay. */
    public record Quota(
            @Schema(description = "Số buổi AI bắt đầu hôm nay (giờ Việt Nam), kể cả buổi đã xóa mềm và buổi tiếp tục.", example = "42") long sessionsToday,
            @Schema(description = "Hạn mức buổi mỗi người mỗi ngày.", example = "20") int perUserDailyLimit,
            @Schema(description = "Số người đã dùng hết hạn mức hôm nay.", example = "1") long usersAtLimitToday,
            @Schema(description = "Số lượt gọi mô hình hôm nay (giờ Thái Bình Dương, như hạn mức của Google) theo từng mô hình, đếm bằng Redis. Rỗng khi chưa gọi mô hình thật.")
            List<LlmCalls> llmCallsToday) {
    }

    /** Số lượt gọi một mô hình hôm nay so với ngân sách. */
    public record LlmCalls(
            @Schema(description = "Tên mô hình.", example = "gemini-3.5-flash-lite") String model,
            @Schema(description = "Số lượt đã gọi hôm nay.", example = "260") long calls,
            @Schema(description = "Ngân sách lượt gọi mỗi ngày mỗi mô hình (`pairup.ai.llm.gemini.daily-budget`; thấp hơn hạn mức thật của Google một chút).", example = "450") int dailyBudget) {
    }
}
