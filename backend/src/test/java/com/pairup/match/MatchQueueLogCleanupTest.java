package com.pairup.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.match.service.MatchQueueLogCleanupJob;
import com.pairup.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Việc dọn nhật ký hàng đợi ghép cặp cũ (MatchQueueLogCleanupJob): xóa theo lúc rời hàng đợi, giữ 100 ngày. Gọi tay purge() vì lịch chạy tự động bị lùi rất xa trong test. */
class MatchQueueLogCleanupTest extends IntegrationTest {

    @Autowired MatchQueueLogCleanupJob job;

    private void log(String outcome, long leftDaysAgo) {
        Instant left = Instant.now().minus(leftDaysAgo, ChronoUnit.DAYS);
        jdbc.update("insert into match_queue_log (user_id, enqueued_at, left_at, outcome) values (null, ?, ?, ?)",
                Timestamp.from(left.minusSeconds(30)), Timestamp.from(left), outcome);
    }

    private List<String> outcomes() {
        return jdbc.queryForList("select outcome from match_queue_log order by left_at", String.class);
    }

    @Test
    @DisplayName("Dọn nhật ký hàng đợi: xóa dòng rời cách đây hơn 100 ngày, giữ dòng mới hơn (kể cả sát mốc), mọi kết cục đều bị xóa như nhau")
    void purgeRemovesOnlyOldRows() {
        log("MATCHED", 200);
        log("CANCELLED", 101);
        log("DISCONNECTED", 150);
        log("BANNED", 120);
        log("MATCHED", 99);          // còn trong thời hạn giữ
        log("CANCELLED", 90);        // trong khoảng xem tối đa của dashboard (90 ngày): không được mất
        log("MATCHED", 0);

        int removed = job.purge();

        assertThat(removed).isEqualTo(4);
        assertThat(outcomes()).containsExactly("MATCHED", "CANCELLED", "MATCHED");
    }

    @Test
    @DisplayName("Dọn nhật ký hàng đợi: không có gì cũ thì không xóa gì; chạy lặp lại vô hại; bảng rỗng không lỗi")
    void purgeIsIdempotent() {
        assertThat(job.purge()).as("bảng rỗng").isZero();
        log("MATCHED", 10);
        log("CANCELLED", 1);

        assertThat(job.purge()).isZero();
        assertThat(job.purge()).isZero();
        assertThat(outcomes()).hasSize(2);

        log("MATCHED", 500);
        assertThat(job.purge()).isEqualTo(1);
        assertThat(job.purge()).as("lần hai không còn gì để xóa").isZero();
        assertThat(outcomes()).hasSize(2);
    }

    @Test
    @DisplayName("Dọn nhật ký hàng đợi: chạy qua điểm vào của lịch (run) cũng xóa được, không lỗi giao dịch")
    void scheduledEntryPointWorks() {
        log("MATCHED", 300);
        log("MATCHED", 5);

        job.run();

        assertThat(outcomes()).hasSize(1);
    }
}
