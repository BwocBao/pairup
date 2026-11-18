package com.pairup.ai.service;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Nhật ký số đo của hai việc gọi mô hình không lưu số đo ở nơi khác: gợi ý ({@code HINT}, hint.v1) và bộ nhớ gia sư ({@code MEMORY}, memory.v1). Mỗi LƯỢT GỌI mô hình một dòng
 * (gợi ý thử lại một lần khi sai định dạng thì có hai dòng): {@code OK}, {@code INVALID} (AI trả sai định dạng), {@code ERROR} (mô hình lỗi, hết hạn mức, quá hạn), và riêng gợi ý
 * {@code LIMIT} (hết lượt dùng AI của buổi nên không gọi mô hình). KHÔNG ghi người dùng, buổi hay nội dung. Ghi nhật ký không bao giờ làm hỏng việc chính: lỗi ghi chỉ ghi log.
 * Dòng quá {@code pairup.ai.call-log-retention} (mặc định 90 ngày) bị xóa định kỳ.
 */
@Component
public class AiCallLog {

    private static final Logger log = LoggerFactory.getLogger(AiCallLog.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final Duration retention;

    public AiCallLog(NamedParameterJdbcTemplate jdbc, @Value("${pairup.ai.call-log-retention:P90D}") Duration retention) {
        this.jdbc = jdbc;
        this.retention = retention;
    }

    /** Ghi một lượt. {@code latencyMs}, {@code provider}, {@code model}, {@code promptVersion} có thể null (lỗi trước khi có câu trả lời, hoặc không gọi mô hình). */
    public void record(String kind, String outcome, String provider, String model, String promptVersion, Integer latencyMs) {
        try {
            jdbc.update("""
                    INSERT INTO ai_call_log (kind, outcome, provider, model_name, prompt_version, latency_ms)
                    VALUES (:kind, :outcome, :provider, :model, :version, :latency)""",
                    new MapSqlParameterSource().addValue("kind", kind).addValue("outcome", outcome).addValue("provider", provider)
                            .addValue("model", model).addValue("version", promptVersion).addValue("latency", latencyMs));
        } catch (RuntimeException e) {
            log.warn("Không ghi được nhật ký gọi mô hình {} {}: {}", kind, outcome, e.toString());
        }
    }

    /** Mili giây từ mốc {@code startNanos} (đo bằng {@link System#nanoTime()}). */
    public static int since(long startNanos) {
        return (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startNanos) / 1_000_000);
    }

    @Scheduled(fixedDelayString = "${pairup.ai.call-log-cleanup-interval:PT6H}", initialDelayString = "${pairup.ai.call-log-cleanup-initial-delay:PT10M}")
    public void run() {
        try {
            int removed = purge();
            if (removed > 0) {
                log.info("Dọn nhật ký gọi mô hình: xóa {} dòng quá {} ngày", removed, retention.toDays());
            }
        } catch (RuntimeException e) {
            log.warn("Dọn nhật ký gọi mô hình lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }

    /** Xóa các dòng quá thời hạn giữ. Trả số dòng đã xóa. */
    public int purge() {
        return jdbc.update("DELETE FROM ai_call_log WHERE created_at < now() - make_interval(secs => :secs)", new MapSqlParameterSource("secs", (double) retention.toSeconds()));
    }
}
