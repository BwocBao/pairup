package com.pairup.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "Kỹ năng trung bình" (màn Hồ sơ) của {@code GET /api/progress}: điểm thành phần trung bình trên các buổi AI có điểm KẾT THÚC gần nhất (mặc định 10), không phụ thuộc tuần.
 * Buổi dựng bằng SQL với giờ kết thúc cách nhau từng ngày.
 */
class AverageSkillsTest extends IntegrationTest {

    private String scenario() {
        return jdbc.queryForObject("select id from scenario order by id limit 1", String.class);
    }

    /** Một buổi AI kết thúc cách đây {@code daysAgo} ngày kèm nhận xét; các điểm có thể null. */
    private UUID session(Account a, String feedbackStatus, int daysAgo, Integer grammar, Integer vocab, Integer fluency, Integer pronunciation) {
        Instant endedAt = Instant.now().minus(daysAgo, ChronoUnit.DAYS);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, started_at, ended_at)"
                        + " values (?, ?, ?, 'B1', 'B1', true, 'TURN', 'END', 'ENDED', ?, ?)",
                id, userId(a.email()), scenario(), Timestamp.from(endedAt.minusSeconds(600)), Timestamp.from(endedAt));
        jdbc.update("insert into ai_feedback (session_id, status, score_total, score_grammar, score_vocab, score_fluency, score_pronunciation, score_version) values (?, ?, 70, ?, ?, ?, ?, 'v1')",
                id, feedbackStatus, grammar, vocab, fluency, pronunciation);
        return id;
    }

    private Api.Resp progress(Account a) {
        return api.get("/api/progress", a.accessToken());
    }

    @Test
    @DisplayName("Chưa có buổi AI nào có điểm: mọi kỹ năng null và sessions = 0")
    void noSessions() {
        Api.Resp r = progress(newVerifiedAccount());

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<Object>at("$.averageSkills.grammar")).isNull();
        assertThat(r.<Object>at("$.averageSkills.vocabulary")).isNull();
        assertThat(r.<Object>at("$.averageSkills.fluency")).isNull();
        assertThat(r.<Object>at("$.averageSkills.pronunciation")).isNull();
        assertThat(r.<Integer>at("$.averageSkills.sessions")).isZero();
    }

    @Test
    @DisplayName("Trung bình cộng từng kỹ năng, làm tròn, kèm số buổi")
    void averagesAndRounding() {
        Account a = newVerifiedAccount();
        session(a, "OK", 1, 80, 70, 60, 90);
        session(a, "OK", 2, 71, 71, 61, 81);

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.averageSkills.sessions")).isEqualTo(2);
        assertThat(r.<Integer>at("$.averageSkills.grammar")).as("(80 + 71) / 2 = 75,5 làm tròn lên").isEqualTo(76);
        assertThat(r.<Integer>at("$.averageSkills.vocabulary")).as("(70 + 71) / 2 = 70,5").isEqualTo(71);
        assertThat(r.<Integer>at("$.averageSkills.fluency")).as("(60 + 61) / 2 = 60,5").isEqualTo(61);
        assertThat(r.<Integer>at("$.averageSkills.pronunciation")).as("(90 + 81) / 2 = 85,5").isEqualTo(86);
    }

    @Test
    @DisplayName("Chỉ lấy 10 buổi kết thúc gần nhất: buổi thứ 11 (cũ hơn) không làm đổi số")
    void onlyTheLatestTen() {
        Account a = newVerifiedAccount();
        for (int day = 1; day <= 10; day++) {
            session(a, "OK", day, 80, 80, 80, 80);
        }
        session(a, "OK", 11, 0, 0, 0, 0);               // buổi thứ 11 rất thấp: phải bị bỏ

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.averageSkills.sessions")).isEqualTo(10);
        assertThat(r.<Integer>at("$.averageSkills.grammar")).isEqualTo(80);
        assertThat(r.<Integer>at("$.averageSkills.vocabulary")).isEqualTo(80);
    }

    @Test
    @DisplayName("Thứ tự theo giờ KẾT THÚC chứ không theo giờ nhận xét được ghi: buổi kết thúc mới nhất luôn nằm trong 10 buổi")
    void orderedByEndTime() {
        Account a = newVerifiedAccount();
        // 10 buổi cũ (hôm kia trở về trước) điểm 50, thêm một buổi mới nhất điểm 100 ghi SAU CÙNG nhưng cũng là mới nhất
        for (int day = 2; day <= 11; day++) {
            session(a, "OK", day, 50, 50, 50, 50);
        }
        session(a, "OK", 0, 100, 100, 100, 100);

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.averageSkills.sessions")).isEqualTo(10);
        assertThat(r.<Integer>at("$.averageSkills.grammar")).as("(100 + 9 x 50) / 10 = 55").isEqualTo(55);
    }

    @Test
    @DisplayName("Điểm null bị bỏ qua: phát âm không có mẫu thì null, kỹ năng khác vẫn có")
    void nullScoresAreSkipped() {
        Account a = newVerifiedAccount();
        session(a, "OK", 1, 80, 70, 60, null);
        session(a, "OK", 2, 60, 90, 80, null);

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.averageSkills.sessions")).isEqualTo(2);
        assertThat(r.<Integer>at("$.averageSkills.grammar")).isEqualTo(70);
        assertThat(r.<Object>at("$.averageSkills.pronunciation")).isNull();
    }

    @Test
    @DisplayName("Điểm null của một buổi không kéo trung bình xuống: phát âm chỉ tính các buổi có điểm phát âm")
    void partialSamplesAverageOverTheirOwnSamples() {
        Account a = newVerifiedAccount();
        session(a, "OK", 1, 80, 80, 80, 90);
        session(a, "OK", 2, 80, 80, 80, null);

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.averageSkills.sessions")).isEqualTo(2);
        assertThat(r.<Integer>at("$.averageSkills.pronunciation")).as("chỉ một mẫu: 90, không phải 45").isEqualTo(90);
    }

    @Test
    @DisplayName("Buổi chưa có điểm (chưa có nhận xét, INSUFFICIENT, FAILED) không tính")
    void onlyScoredSessionsCount() {
        Account a = newVerifiedAccount();
        session(a, "OK", 1, 80, 80, 80, 80);
        // buổi đã kết thúc nhưng nhận xét chưa được chấm (chưa có dòng ai_feedback)
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, started_at, ended_at)"
                        + " values (?, ?, ?, 'B1', 'B1', true, 'TURN', 'END', 'ENDED', now() - interval '10 minutes', now())",
                UUID.randomUUID(), userId(a.email()), scenario());
        session(a, "INSUFFICIENT", 0, 10, 10, 10, 10);
        session(a, "FAILED", 0, 10, 10, 10, 10);

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.averageSkills.sessions")).isEqualTo(1);
        assertThat(r.<Integer>at("$.averageSkills.grammar")).isEqualTo(80);
    }

    @Test
    @DisplayName("Mỗi người một bộ số riêng; buổi đã xóa mềm vẫn tính (cùng quy ước với tiến độ lên trình độ)")
    void perUserAndSoftDeletedStillCounts() {
        Account a = newVerifiedAccount();
        Account b = newVerifiedAccount();
        UUID deleted = session(a, "OK", 1, 90, 90, 90, 90);
        session(b, "OK", 1, 10, 10, 10, 10);
        jdbc.update("update ai_session set deleted_at = now() where id = ?", deleted);

        Api.Resp ra = progress(a);
        Api.Resp rb = progress(b);

        assertThat(ra.<Integer>at("$.averageSkills.sessions")).isEqualTo(1);
        assertThat(ra.<Integer>at("$.averageSkills.grammar")).isEqualTo(90);
        assertThat(rb.<Integer>at("$.averageSkills.grammar")).isEqualTo(10);
    }
}
