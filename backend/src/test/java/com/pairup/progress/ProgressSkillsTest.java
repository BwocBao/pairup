package com.pairup.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.progress.dto.ProgressSkillsResponse.Skill;
import com.pairup.progress.service.GoalCalendar;
import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * "Kỹ năng so với tuần trước" của {@code GET /api/progress}: điểm thành phần trung bình của các buổi AI có điểm, tuần này (từ thứ Hai giờ Việt Nam) so với tuần trước.
 * Buổi dựng bằng SQL với giờ kết thúc đặt đúng quanh ranh giới tuần.
 */
class ProgressSkillsTest extends IntegrationTest {

    @Autowired GoalCalendar calendar;

    private Instant thisMonday() {
        return calendar.today().with(DayOfWeek.MONDAY).atStartOfDay(calendar.zone()).toInstant();
    }

    private String scenario() {
        return jdbc.queryForObject("select id from scenario order by id limit 1", String.class);
    }

    /** Một buổi AI kết thúc lúc {@code endedAt} kèm nhận xét; các điểm có thể null. */
    private UUID session(Account a, String feedbackStatus, Instant endedAt, Integer grammar, Integer vocab, Integer fluency, Integer pronunciation) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, started_at, ended_at)"
                        + " values (?, ?, ?, 'B1', 'B1', true, 'TURN', 'END', 'ENDED', ?, ?)",
                id, userId(a.email()), scenario(), Timestamp.from(endedAt.minusSeconds(600)), Timestamp.from(endedAt));
        jdbc.update("insert into ai_feedback (session_id, status, score_total, score_grammar, score_vocab, score_fluency, score_pronunciation, score_version) values (?, ?, 70, ?, ?, ?, ?, 'v1')",
                id, feedbackStatus, grammar, vocab, fluency, pronunciation);
        return id;
    }

    private Instant thisWeek() {
        return thisMonday().plusSeconds(60);              // một phút sau 00:00 thứ Hai
    }

    private Instant lastWeek() {
        return thisMonday().minus(Duration.ofDays(3));    // giữa tuần trước
    }

    private Api.Resp progress(Account a) {
        return api.get("/api/progress", a.accessToken());
    }

    @Test
    @DisplayName("Điểm trung bình từng kỹ năng của tuần này và tuần trước, thay đổi = tuần này trừ tuần trước (trên số đã làm tròn), kèm số buổi và hai ngày thứ Hai")
    void averagesAndChanges() {
        Account a = newVerifiedAccount();
        session(a, "OK", thisWeek(), 80, 70, 60, 90);
        session(a, "OK", thisWeek().plusSeconds(3600), 70, 71, 61, 80);
        session(a, "OK", lastWeek(), 60, 90, 50, 70);
        session(a, "OK", lastWeek().minusSeconds(86_400), 61, 80, 49, 71);
        session(a, "OK", lastWeek().minusSeconds(2 * 86_400), 60, 85, 51, 69);

        Api.Resp r = progress(a);

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<Integer>at("$.skills.sessionsThisWeek")).isEqualTo(2);
        assertThat(r.<Integer>at("$.skills.sessionsLastWeek")).isEqualTo(3);
        assertThat(r.<Integer>at("$.skills.grammar.thisWeek")).as("(80 + 70) / 2").isEqualTo(75);
        assertThat(r.<Integer>at("$.skills.grammar.lastWeek")).as("(60 + 61 + 60) / 3 = 60,33").isEqualTo(60);
        assertThat(r.<Integer>at("$.skills.grammar.change")).isEqualTo(15);
        assertThat(r.<Integer>at("$.skills.vocabulary.thisWeek")).as("70,5 làm tròn lên").isEqualTo(71);
        assertThat(r.<Integer>at("$.skills.vocabulary.lastWeek")).isEqualTo(85);
        assertThat(r.<Integer>at("$.skills.vocabulary.change")).as("71 - 85, có thể âm").isEqualTo(-14);
        assertThat(r.<Integer>at("$.skills.fluency.change")).as("61 - 50").isEqualTo(11);
        assertThat(r.<Integer>at("$.skills.pronunciation.thisWeek")).isEqualTo(85);
        assertThat(r.<Integer>at("$.skills.pronunciation.lastWeek")).isEqualTo(70);
        assertThat(r.<String>at("$.skills.thisWeekStart")).isEqualTo(calendar.today().with(DayOfWeek.MONDAY).toString());
        assertThat(r.<String>at("$.skills.lastWeekStart")).isEqualTo(calendar.today().with(DayOfWeek.MONDAY).minusWeeks(1).toString());
    }

    @Test
    @DisplayName("Ranh giới tuần theo giờ Việt Nam: 00:00 thứ Hai là tuần này, một giây trước đó là tuần trước; buổi từ hai tuần trước không tính")
    void weekBoundaries() {
        Account a = newVerifiedAccount();
        session(a, "OK", thisMonday(), 90, 90, 90, 90);                              // đúng 00:00 thứ Hai
        session(a, "OK", thisMonday().minusSeconds(1), 50, 50, 50, 50);              // 23:59:59 Chủ nhật
        session(a, "OK", thisMonday().minus(Duration.ofDays(7)), 10, 10, 10, 10);    // đúng 00:00 thứ Hai tuần trước: tuần trước
        session(a, "OK", thisMonday().minus(Duration.ofDays(7)).minusSeconds(1), 0, 0, 0, 0);   // hai tuần trước: không tính

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.skills.sessionsThisWeek")).isEqualTo(1);
        assertThat(r.<Integer>at("$.skills.sessionsLastWeek")).isEqualTo(2);
        assertThat(r.<Integer>at("$.skills.grammar.thisWeek")).isEqualTo(90);
        assertThat(r.<Integer>at("$.skills.grammar.lastWeek")).as("(50 + 10) / 2").isEqualTo(30);
        assertThat(r.<Integer>at("$.skills.grammar.change")).isEqualTo(60);
    }

    @Test
    @DisplayName("Chỉ nhận xét có điểm (OK) của chính mình: INSUFFICIENT, FAILED và buổi người khác không tính; buổi đã xóa mềm vẫn tính (điểm được giữ)")
    void onlyMyScoredSessionsCount() {
        Account a = newVerifiedAccount();
        Account other = newVerifiedAccount();
        session(a, "OK", thisWeek(), 80, 80, 80, 80);
        session(a, "INSUFFICIENT", thisWeek(), 10, 10, 10, 10);
        session(a, "FAILED", thisWeek(), 20, 20, 20, 20);
        session(other, "OK", thisWeek(), 0, 0, 0, 0);
        UUID deleted = session(a, "OK", thisWeek().plusSeconds(60), 60, 60, 60, 60);
        jdbc.update("update ai_session set deleted_at = now() where id = ?", deleted);

        Api.Resp r = progress(a);

        assertThat(r.<Integer>at("$.skills.sessionsThisWeek")).isEqualTo(2);
        assertThat(r.<Integer>at("$.skills.grammar.thisWeek")).as("(80 + 60) / 2").isEqualTo(70);
    }

    @Test
    @DisplayName("Thiếu dữ liệu một tuần: số tuần đó là null và change là null (app ẩn so sánh, không hiện 0); điểm null (phát âm không có độ tin cậy) bỏ qua, cả tuần null thì kỹ năng đó null")
    void missingDataIsNullNotZero() {
        Account a = newVerifiedAccount();
        session(a, "OK", thisWeek(), 80, 70, 60, null);
        session(a, "OK", thisWeek().plusSeconds(60), 90, 72, 62, null);

        Api.Resp onlyThisWeek = progress(a);

        assertThat(onlyThisWeek.<Integer>at("$.skills.grammar.thisWeek")).isEqualTo(85);
        assertThat(onlyThisWeek.<Object>at("$.skills.grammar.lastWeek")).isNull();
        assertThat(onlyThisWeek.<Object>at("$.skills.grammar.change")).as("thiếu tuần trước").isNull();
        assertThat(onlyThisWeek.<Object>at("$.skills.pronunciation.thisWeek")).as("không có điểm phát âm nào").isNull();
        assertThat(onlyThisWeek.<Object>at("$.skills.pronunciation.change")).isNull();
        assertThat(onlyThisWeek.<Integer>at("$.skills.sessionsLastWeek")).isZero();

        Account b = newVerifiedAccount();
        session(b, "OK", lastWeek(), 70, 70, 70, 70);
        Api.Resp onlyLastWeek = progress(b);
        assertThat(onlyLastWeek.<Object>at("$.skills.grammar.thisWeek")).isNull();
        assertThat(onlyLastWeek.<Integer>at("$.skills.grammar.lastWeek")).isEqualTo(70);
        assertThat(onlyLastWeek.<Object>at("$.skills.grammar.change")).isNull();
        assertThat(onlyLastWeek.<Integer>at("$.skills.sessionsThisWeek")).isZero();
    }

    @Test
    @DisplayName("Chưa có buổi AI nào: các số là null, số buổi là 0 (vẫn có hai ngày thứ Hai), phần còn lại của màn Tiến bộ không đổi")
    void noAiSessions() {
        Account a = newVerifiedAccount();

        Api.Resp r = progress(a);

        assertThat(r.status()).isEqualTo(200);
        for (String skill : new String[] {"grammar", "vocabulary", "fluency", "pronunciation"}) {
            assertThat(r.<Object>at("$.skills." + skill + ".thisWeek")).as(skill).isNull();
            assertThat(r.<Object>at("$.skills." + skill + ".lastWeek")).isNull();
            assertThat(r.<Object>at("$.skills." + skill + ".change")).isNull();
        }
        assertThat(r.<Integer>at("$.skills.sessionsThisWeek")).isZero();
        assertThat(r.<Integer>at("$.skills.sessionsLastWeek")).isZero();
        assertThat(r.<String>at("$.skills.thisWeekStart")).isNotBlank();
        assertThat(r.has("$.streak")).isTrue();
        assertThat(r.has("$.level")).isTrue();
    }

    @Test
    @DisplayName("Skill.of: làm tròn từng trung bình rồi mới trừ (số hiển thị cộng trừ khớp nhau), null giữ null")
    void skillRoundsBeforeSubtracting() {
        assertThat(Skill.of(70.5, 60.4)).isEqualTo(new Skill(71, 60, 11));
        assertThat(Skill.of(60.4, 70.5)).isEqualTo(new Skill(60, 71, -11));
        assertThat(Skill.of(75.0, 75.0)).isEqualTo(new Skill(75, 75, 0));
        assertThat(Skill.of(80.0, null)).isEqualTo(new Skill(80, null, null));
        assertThat(Skill.of(null, 80.0)).isEqualTo(new Skill(null, 80, null));
        assertThat(Skill.of(null, null)).isEqualTo(new Skill(null, null, null));
    }
}
