package com.pairup.admin.metrics;

import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.ModelUsage;
import com.pairup.admin.metrics.dto.AdminAiMetricsResponse.VersionUsage;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Truy vấn số liệu gia sư AI cho admin (chỉ đọc): tính trực tiếp từ ai_session, ai_turn (độ trễ, TTFT, token, mô hình, phiên bản lời dặn được ghi lúc worker đáp) và ai_feedback,
 * không có bảng thống kê riêng nên luôn khớp dữ liệu thật. Buổi người dùng đã xóa mềm vẫn được tính (là số liệu dùng hệ thống, không phải nội dung).
 */
@Repository
public class AdminAiMetricsRepository {

    /** Đếm buổi. */
    public record SessionCounts(long total, long active, long ended, long abandoned, long resumed, long learners, Double avgTurns) {
    }

    /** Thô của lời đáp: đếm theo trạng thái, độ trễ, TTFT, token. */
    public record ReplyStats(long done, long failed, long cancelled, Double avgLatency, Double p50Latency, Double p95Latency,
                             Double avgTtft, Double p50Ttft, Double p95Ttft, long tokensIn, long tokensOut, Double tokensPerSecond) {
    }

    /** Kiểm lỗi từng câu. */
    public record CheckCounts(long done, long failed, long pending) {
    }

    /** Nhận xét cuối buổi. */
    public record FeedbackCounts(long ok, long insufficient, long failed) {
    }

    /** Thô của nhật ký gọi mô hình theo một loại việc. */
    public record CallCounts(long ok, long invalid, long error, long limited, Double avgLatency, Double p50Latency, Double p95Latency) {
    }

    /** Hạn mức buổi hôm nay. */
    public record QuotaToday(long sessions, long usersAtLimit) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public AdminAiMetricsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource since(Instant since) {
        return new MapSqlParameterSource("since", Timestamp.from(since));
    }

    private static Double nullable(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        return rs.getObject(column) == null ? null : rs.getDouble(column);
    }

    public SessionCounts sessions(Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS total,
                       COUNT(*) FILTER (WHERE status = 'ACTIVE') AS active,
                       COUNT(*) FILTER (WHERE status = 'ENDED') AS ended,
                       COUNT(*) FILTER (WHERE status = 'ABANDONED') AS abandoned,
                       COUNT(*) FILTER (WHERE resumed_from_id IS NOT NULL) AS resumed,
                       COUNT(DISTINCT user_id) AS learners,
                       AVG(turn_count) FILTER (WHERE status <> 'ACTIVE') AS avg_turns
                  FROM ai_session WHERE started_at >= :since""", since(since),
                (rs, i) -> new SessionCounts(rs.getLong("total"), rs.getLong("active"), rs.getLong("ended"), rs.getLong("abandoned"), rs.getLong("resumed"),
                        rs.getLong("learners"), nullable(rs, "avg_turns")));
    }

    /** Lời đáp: độ trễ và TTFT chỉ tính lời đáp thành công (DONE) có ghi số đo; lượt đang chờ (PENDING) không tính vào đâu. */
    public ReplyStats replies(Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE reply_status = 'DONE') AS done,
                       COUNT(*) FILTER (WHERE reply_status = 'FAILED') AS failed,
                       COUNT(*) FILTER (WHERE reply_status = 'CANCELLED') AS cancelled,
                       AVG(latency_ms) FILTER (WHERE reply_status = 'DONE' AND latency_ms IS NOT NULL) AS avg_latency,
                       PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY latency_ms) FILTER (WHERE reply_status = 'DONE' AND latency_ms IS NOT NULL) AS p50_latency,
                       PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY latency_ms) FILTER (WHERE reply_status = 'DONE' AND latency_ms IS NOT NULL) AS p95_latency,
                       AVG(ttft_ms) FILTER (WHERE reply_status = 'DONE' AND ttft_ms IS NOT NULL) AS avg_ttft,
                       PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY ttft_ms) FILTER (WHERE reply_status = 'DONE' AND ttft_ms IS NOT NULL) AS p50_ttft,
                       PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY ttft_ms) FILTER (WHERE reply_status = 'DONE' AND ttft_ms IS NOT NULL) AS p95_ttft,
                       COALESCE(SUM(tokens_in) FILTER (WHERE reply_status = 'DONE'), 0) AS tokens_in,
                       COALESCE(SUM(tokens_out) FILTER (WHERE reply_status = 'DONE'), 0) AS tokens_out,
                       AVG(tokens_out * 1000.0 / latency_ms) FILTER (WHERE reply_status = 'DONE' AND latency_ms > 0 AND tokens_out > 0) AS tokens_per_second
                  FROM ai_turn WHERE created_at >= :since""", since(since),
                (rs, i) -> new ReplyStats(rs.getLong("done"), rs.getLong("failed"), rs.getLong("cancelled"), nullable(rs, "avg_latency"), nullable(rs, "p50_latency"),
                        nullable(rs, "p95_latency"), nullable(rs, "avg_ttft"), nullable(rs, "p50_ttft"), nullable(rs, "p95_ttft"), rs.getLong("tokens_in"),
                        rs.getLong("tokens_out"), nullable(rs, "tokens_per_second")));
    }

    /** Nhật ký gọi mô hình của {@code kind} (HINT hoặc MEMORY) từ {@code since}; độ trễ chỉ tính lượt có trả lời (OK, INVALID). */
    public CallCounts calls(String kind, Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE outcome = 'OK') AS ok,
                       COUNT(*) FILTER (WHERE outcome = 'INVALID') AS invalid,
                       COUNT(*) FILTER (WHERE outcome = 'ERROR') AS error,
                       COUNT(*) FILTER (WHERE outcome = 'LIMIT') AS limited,
                       AVG(latency_ms) FILTER (WHERE outcome IN ('OK', 'INVALID') AND latency_ms IS NOT NULL) AS avg_latency,
                       PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY latency_ms) FILTER (WHERE outcome IN ('OK', 'INVALID') AND latency_ms IS NOT NULL) AS p50_latency,
                       PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY latency_ms) FILTER (WHERE outcome IN ('OK', 'INVALID') AND latency_ms IS NOT NULL) AS p95_latency
                  FROM ai_call_log WHERE kind = :kind AND created_at >= :since""", since(since).addValue("kind", kind),
                (rs, i) -> new CallCounts(rs.getLong("ok"), rs.getLong("invalid"), rs.getLong("error"), rs.getLong("limited"),
                        nullable(rs, "avg_latency"), nullable(rs, "p50_latency"), nullable(rs, "p95_latency")));
    }

    public CheckCounts checks(Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE correction_status = 'DONE') AS done,
                       COUNT(*) FILTER (WHERE correction_status = 'FAILED') AS failed,
                       COUNT(*) FILTER (WHERE correction_status = 'PENDING') AS pending
                  FROM ai_turn WHERE created_at >= :since""", since(since),
                (rs, i) -> new CheckCounts(rs.getLong("done"), rs.getLong("failed"), rs.getLong("pending")));
    }

    public FeedbackCounts feedbacks(Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE status = 'OK') AS ok,
                       COUNT(*) FILTER (WHERE status = 'INSUFFICIENT') AS insufficient,
                       COUNT(*) FILTER (WHERE status = 'FAILED') AS failed
                  FROM ai_feedback WHERE created_at >= :since""", since(since),
                (rs, i) -> new FeedbackCounts(rs.getLong("ok"), rs.getLong("insufficient"), rs.getLong("failed")));
    }

    /** Lời đáp thành công theo nhà cung cấp và mô hình (nhiều nhất trước). Lời đáp dở dang (luồng đứt) không ghi nhà cung cấp nên không có ở đây. */
    public List<ModelUsage> models(Instant since) {
        return jdbc.query("""
                SELECT provider, model_name, COUNT(*) AS replies, AVG(latency_ms) AS avg_latency, AVG(ttft_ms) AS avg_ttft
                  FROM ai_turn WHERE created_at >= :since AND reply_status = 'DONE' AND provider IS NOT NULL
                 GROUP BY provider, model_name ORDER BY replies DESC, provider, model_name""", since(since),
                (rs, i) -> new ModelUsage(rs.getString("provider"), rs.getString("model_name"), rs.getLong("replies"), nullable(rs, "avg_latency"), nullable(rs, "avg_ttft")));
    }

    public List<VersionUsage> promptVersions(Instant since) {
        return jdbc.query("""
                SELECT prompt_version, COUNT(*) AS replies FROM ai_turn
                 WHERE created_at >= :since AND reply_status = 'DONE' AND prompt_version IS NOT NULL
                 GROUP BY prompt_version ORDER BY replies DESC, prompt_version""", since(since),
                (rs, i) -> new VersionUsage(rs.getString("prompt_version"), rs.getLong("replies")));
    }

    /** Buổi bắt đầu từ {@code startOfToday} (00:00 hôm nay giờ Việt Nam) và số người đã đủ {@code limit} buổi. */
    public QuotaToday quotaToday(Instant startOfToday, int limit) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(n), 0) AS sessions, COUNT(*) FILTER (WHERE n >= :limit) AS at_limit
                  FROM (SELECT COUNT(*) AS n FROM ai_session WHERE started_at >= :since GROUP BY user_id) t""",
                since(startOfToday).addValue("limit", limit),
                (rs, i) -> new QuotaToday(rs.getLong("sessions"), rs.getLong("at_limit")));
    }
}
