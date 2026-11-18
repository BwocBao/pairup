package com.pairup.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.pairup.ai.service.AiCallLog;
import com.pairup.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Nhật ký gọi mô hình của gợi ý và bộ nhớ: ghi một dòng số đo, không bao giờ làm hỏng việc chính, và tự xóa dòng cũ. */
class AiCallLogTest extends IntegrationTest {

    @Autowired AiCallLog callLog;

    @Test
    void recordWritesOneRowOfMeasurementsOnly() {
        jdbc.update("delete from ai_call_log");

        callLog.record("HINT", "OK", "FREE_API", "gemini-x", "hint.v1", 1234);

        var row = jdbc.queryForMap("select kind, outcome, provider, model_name, prompt_version, latency_ms from ai_call_log");
        assertThat(row).containsEntry("kind", "HINT").containsEntry("outcome", "OK").containsEntry("provider", "FREE_API").containsEntry("model_name", "gemini-x")
                .containsEntry("prompt_version", "hint.v1").containsEntry("latency_ms", 1234);
    }

    @Test
    @DisplayName("Ghi nhật ký lỗi (dữ liệu sai ràng buộc) không ném lỗi ra ngoài: việc chính không bao giờ hỏng vì nhật ký")
    void aFailureToLogNeverBreaksTheCaller() {
        jdbc.update("delete from ai_call_log");

        assertThatCode(() -> callLog.record("NOT_A_KIND", "OK", null, null, null, 1)).doesNotThrowAnyException();
        assertThatCode(() -> callLog.record("HINT", "WEIRD", null, null, null, 1)).doesNotThrowAnyException();

        assertThat(jdbc.queryForObject("select count(*) from ai_call_log", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Dọn nhật ký: xóa dòng quá thời hạn giữ (90 ngày), giữ dòng mới hơn")
    void purgeRemovesOnlyOldRows() {
        jdbc.update("delete from ai_call_log");
        jdbc.update("insert into ai_call_log (kind, outcome, created_at) values ('HINT', 'OK', now() - interval '91 days')");
        jdbc.update("insert into ai_call_log (kind, outcome, created_at) values ('MEMORY', 'OK', now() - interval '89 days')");
        jdbc.update("insert into ai_call_log (kind, outcome) values ('HINT', 'ERROR')");

        int removed = callLog.purge();

        assertThat(removed).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from ai_call_log", Integer.class)).isEqualTo(2);
    }

    @Test
    void sinceMeasuresMilliseconds() throws InterruptedException {
        long start = System.nanoTime();
        Thread.sleep(30);
        assertThat(AiCallLog.since(start)).isBetween(25, 2000);
    }
}
