package com.pairup.progress.service;

import com.pairup.progress.dto.AverageSkillsResponse;
import com.pairup.progress.dto.ProgressSkillsResponse;
import com.pairup.progress.dto.ProgressSkillsResponse.Skill;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * "KỸ NĂNG SO VỚI TUẦN TRƯỚC" của màn Tiến bộ: điểm thành phần (ngữ pháp, từ vựng, lưu loát, phát âm) trung bình của các buổi luyện với gia sư AI, tuần này so với tuần trước.
 *
 * <b>Buổi nào tính:</b> nhận xét có điểm ({@code ai_feedback.status = OK}), tính theo lúc KẾT THÚC buổi ({@code ai_session.ended_at}). Buổi người dùng đã xóa mềm vẫn tính (điểm được giữ lại
 * khi xóa, cùng quy ước với tiến độ lên trình độ); buổi tự đóng vì bỏ quên không có nhận xét nên không có mặt.
 * <b>Tuần:</b> từ thứ Hai 00:00 giờ Việt Nam (cùng quy ước với {@code totals.week}). Tuần này là từ thứ Hai đến lúc gọi, tuần trước là cả tuần liền trước.
 * <b>Trung bình</b> là trung bình cộng điểm từng buổi (mỗi buổi một phiếu); điểm null (ví dụ phát âm khi app không gửi độ tin cậy) bị bỏ qua, nên một kỹ năng có thể có mẫu ít hơn tổng số buổi.
 *
 * <p>Ngoài ra {@link #averageOf} cho "Kỹ năng trung bình" của màn Hồ sơ: trung bình các điểm đó trên {@code averageSessions} buổi có điểm KẾT THÚC gần nhất (không phân biệt tuần).</p>
 */
@Component
public class SkillProgressCalculator {

    private final NamedParameterJdbcTemplate jdbc;
    private final GoalCalendar calendar;
    private final int averageSessions;

    public SkillProgressCalculator(NamedParameterJdbcTemplate jdbc, GoalCalendar calendar,
                                   @Value("${pairup.progress.average-skill-sessions:10}") int averageSessions) {
        this.jdbc = jdbc;
        this.calendar = calendar;
        this.averageSessions = Math.max(1, averageSessions);
    }

    /**
     * Trung bình từng kỹ năng trên các buổi có điểm ({@code ai_feedback.status = OK}) kết thúc gần nhất, tối đa {@code averageSessions} buổi. Buổi đã xóa mềm vẫn tính
     * (cùng quy ước với tiến độ lên trình độ). Kỹ năng không có mẫu nào là null; không có buổi nào thì mọi kỹ năng null và {@code sessions} = 0.
     */
    public AverageSkillsResponse averageOf(Long userId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS n, AVG(grammar) AS grammar, AVG(vocab) AS vocab, AVG(fluency) AS fluency, AVG(pron) AS pron
                  FROM (SELECT f.score_grammar AS grammar, f.score_vocab AS vocab, f.score_fluency AS fluency, f.score_pronunciation AS pron
                          FROM ai_feedback f JOIN ai_session s ON s.id = f.session_id
                         WHERE s.user_id = :me AND f.status = 'OK' AND s.ended_at IS NOT NULL
                         ORDER BY s.ended_at DESC, s.id LIMIT :n) recent""",
                new MapSqlParameterSource("me", userId).addValue("n", averageSessions),
                (rs, i) -> new AverageSkillsResponse(rounded(rs, "grammar"), rounded(rs, "vocab"), rounded(rs, "fluency"), rounded(rs, "pron"), rs.getInt("n")));
    }

    private static Integer rounded(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        Double value = avg(rs, column);
        return value == null ? null : (int) Math.round(value);
    }

    public ProgressSkillsResponse of(Long userId, LocalDate today) {
        LocalDate thisStart = today.with(DayOfWeek.MONDAY);
        LocalDate lastStart = thisStart.minusWeeks(1);
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE s.ended_at >= :thisStart) AS n_this,
                       COUNT(*) FILTER (WHERE s.ended_at < :thisStart) AS n_last,
                       AVG(f.score_grammar) FILTER (WHERE s.ended_at >= :thisStart) AS grammar_this,
                       AVG(f.score_grammar) FILTER (WHERE s.ended_at < :thisStart) AS grammar_last,
                       AVG(f.score_vocab) FILTER (WHERE s.ended_at >= :thisStart) AS vocab_this,
                       AVG(f.score_vocab) FILTER (WHERE s.ended_at < :thisStart) AS vocab_last,
                       AVG(f.score_fluency) FILTER (WHERE s.ended_at >= :thisStart) AS fluency_this,
                       AVG(f.score_fluency) FILTER (WHERE s.ended_at < :thisStart) AS fluency_last,
                       AVG(f.score_pronunciation) FILTER (WHERE s.ended_at >= :thisStart) AS pron_this,
                       AVG(f.score_pronunciation) FILTER (WHERE s.ended_at < :thisStart) AS pron_last
                  FROM ai_feedback f JOIN ai_session s ON s.id = f.session_id
                 WHERE s.user_id = :me AND f.status = 'OK' AND s.ended_at >= :lastStart""",
                new MapSqlParameterSource("me", userId)
                        .addValue("thisStart", Timestamp.from(thisStart.atStartOfDay(calendar.zone()).toInstant()))
                        .addValue("lastStart", Timestamp.from(lastStart.atStartOfDay(calendar.zone()).toInstant())),
                (rs, i) -> new ProgressSkillsResponse(
                        Skill.of(avg(rs, "grammar_this"), avg(rs, "grammar_last")),
                        Skill.of(avg(rs, "vocab_this"), avg(rs, "vocab_last")),
                        Skill.of(avg(rs, "fluency_this"), avg(rs, "fluency_last")),
                        Skill.of(avg(rs, "pron_this"), avg(rs, "pron_last")),
                        rs.getInt("n_this"), rs.getInt("n_last"), thisStart, lastStart));
    }

    private static Double avg(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        return rs.getObject(column) == null ? null : rs.getDouble(column);
    }
}
