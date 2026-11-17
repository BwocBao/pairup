package com.pairup.progress.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TỰ NÂNG TRÌNH ĐỘ (thay cho bài kiểm tra đầu vào). Gọi sau khi một buổi luyện AI vừa có điểm ({@code AiFeedbackWorker}); người dùng không tự đổi và không bị hạ.
 *
 * Trong MỘT giao dịch: khóa dòng người dùng (hai lần đánh giá cùng lúc xếp hàng, nên không bao giờ nâng hai lần), kiểm tra
 *  (a) còn mức kế tiếp, (b) đã cách lần đổi trình độ gần nhất ít nhất {@code pairup.level.min-days-between} ngày,
 *  (c) đủ ba điều kiện của {@link LevelProgressCalculator}. Đủ thì nâng ĐÚNG MỘT mức và, cùng giao dịch: đổi {@code level} và {@code level_changed_at}
 *  (các điều kiện tính lại từ đầu), thêm dòng level_history (AUTO), thông báo LEVEL_UP (kèm "từ" và "đến"), đánh dấu bản nhận xét của buổi vừa chấm
 *  (để app hiện popup chúc mừng), và phát sự kiện {@link LevelUp} để đẩy thông báo sau khi commit.
 *
 * Gọi lặp lại an toàn: sau khi nâng, mốc thời gian mới làm điều kiện (b) và (c) không còn đạt nên lần gọi sau không làm gì.
 * Chỉ đánh giá sau buổi AI có điểm (theo đặc tả): phút và chuỗi ngày đạt sau cùng nhờ cuộc gọi với người sẽ được tính ở buổi AI kế tiếp.
 */
@Service
public class LevelUpService {

    private static final Logger log = LoggerFactory.getLogger(LevelUpService.class);

    /** Người dùng vừa được nâng trình độ (phát trong giao dịch; bộ nghe AFTER_COMMIT đẩy thông báo FCM). */
    public record LevelUp(Long userId, String fromLevel, String toLevel) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final LevelRules rules;
    private final LevelProgressCalculator calculator;
    private final ApplicationEventPublisher events;

    public LevelUpService(NamedParameterJdbcTemplate jdbc, LevelRules rules, LevelProgressCalculator calculator, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.calculator = calculator;
        this.events = events;
    }

    /**
     * Đánh giá và nâng nếu đủ. {@code triggeringSession} là buổi AI vừa được chấm (bản nhận xét của nó được đánh dấu khi có nâng); có thể null.
     * Trả mức vừa nâng, hoặc rỗng nếu không nâng.
     */
    @Transactional
    public Optional<LevelUp> evaluate(Long userId, UUID triggeringSession) {
        List<Row> rows = jdbc.query("""
                SELECT level, level_changed_at,
                       level_changed_at <= now() - make_interval(days => :days) AS old_enough
                  FROM users WHERE id = :id FOR UPDATE""",
                new MapSqlParameterSource("id", userId).addValue("days", rules.minDaysBetween()),
                (rs, i) -> new Row(rs.getString("level"), rs.getTimestamp("level_changed_at").toInstant(), rs.getBoolean("old_enough")));
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Row user = rows.get(0);
        Optional<String> next = rules.next(user.level());
        if (next.isEmpty() || !user.oldEnough()) {
            return Optional.empty();
        }
        if (!calculator.of(userId, user.changedAt()).meetsAll(rules, next.get())) {
            return Optional.empty();
        }

        String to = next.get();
        Timestamp now = Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MICROS));
        MapSqlParameterSource p = new MapSqlParameterSource("id", userId).addValue("from", user.level()).addValue("to", to).addValue("now", now);
        jdbc.update("UPDATE users SET level = :to, level_changed_at = :now WHERE id = :id", p);
        jdbc.update("INSERT INTO level_history (user_id, from_level, to_level, reason, created_at) VALUES (:id, :from, :to, 'AUTO', :now)", p);
        jdbc.update("INSERT INTO notification (user_id, type, payload) VALUES (:id, 'LEVEL_UP', CAST(:payload AS jsonb))",
                p.addValue("payload", "{\"from_level\":\"" + user.level() + "\",\"to_level\":\"" + to + "\"}"));
        if (triggeringSession != null) {
            jdbc.update("UPDATE ai_feedback SET level_up_from = :from, level_up_to = :to WHERE session_id = :session",
                    p.addValue("session", triggeringSession));
        }
        log.info("Tự nâng trình độ userId={} {} -> {}", userId, user.level(), to);
        LevelUp event = new LevelUp(userId, user.level(), to);
        events.publishEvent(event);
        return Optional.of(event);
    }

    private record Row(String level, Instant changedAt, boolean oldEnough) {
    }
}
