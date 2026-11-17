package com.pairup.ai.service;

import com.pairup.ai.dto.AiFeedbackResponse;
import com.pairup.common.error.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Đọc bản nhận xét cuối buổi (do {@code AiFeedbackWorker} ghi). Chỉ ĐỌC: điểm không bao giờ tính lại khi đọc.
 *
 * Quy tắc: không phải buổi của mình, đã xóa hoặc không có thì 404; buổi còn ACTIVE thì 409 SESSION_ACTIVE; buổi ABANDONED (tự đóng) thì 409 SESSION_ABANDONED
 * (không có nhận xét); buổi ENDED mà worker chưa ghi thì trả status PENDING để app hỏi lại sau vài giây.
 */
@Service
public class AiFeedbackService {

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;

    public AiFeedbackService(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public AiFeedbackResponse get(Long me, UUID sessionId) {
        MapSqlParameterSource p = new MapSqlParameterSource("id", sessionId).addValue("me", me);
        String status = jdbc.query("SELECT status FROM ai_session WHERE id = :id AND user_id = :me AND deleted_at IS NULL", p,
                (rs, i) -> rs.getString("status")).stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện này"));
        if ("ACTIVE".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ACTIVE", "Buổi luyện chưa kết thúc nên chưa có nhận xét");
        }
        if ("ABANDONED".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ABANDONED", "Buổi này tự đóng vì không hoạt động quá lâu nên không có nhận xét");
        }
        List<AiFeedbackResponse> rows = jdbc.query("""
                SELECT f.status, f.score_total, f.score_grammar, f.score_vocab, f.score_fluency, f.score_pronunciation, f.label, f.wpm,
                       f.word_count, f.error_count, CAST(f.details AS text) AS details, f.level_up_from, f.level_up_to,
                       (SELECT p.score_total FROM ai_feedback p JOIN ai_session ps ON ps.id = p.session_id
                         WHERE ps.user_id = :me AND ps.deleted_at IS NULL AND p.status = 'OK'
                           AND ps.started_at < s.started_at ORDER BY ps.started_at DESC LIMIT 1) AS previous_score
                  FROM ai_feedback f JOIN ai_session s ON s.id = f.session_id WHERE f.session_id = :id""", p, (rs, i) -> {
            Integer total = integer(rs.getObject("score_total"));
            Integer previous = integer(rs.getObject("previous_score"));
            JsonNode details = rs.getString("details") == null ? null : json.readTree(rs.getString("details"));
            Object wpm = rs.getObject("wpm");
            return new AiFeedbackResponse(rs.getString("status"), total, integer(rs.getObject("score_grammar")), integer(rs.getObject("score_vocab")),
                    integer(rs.getObject("score_fluency")), integer(rs.getObject("score_pronunciation")), rs.getString("label"),
                    wpm == null ? null : Math.round(((Number) wpm).doubleValue() * 10) / 10.0, integer(rs.getObject("word_count")),
                    integer(rs.getObject("error_count")), errors(details), text(details, "vocab_comment_vi"), newWords(details), strings(details, "strengths_vi"), recurring(details), text(details, "suggestion_vi"),
                    total == null ? null : previous, total == null || previous == null ? null : total - previous,
                    rs.getString("level_up_to") == null ? null : new AiFeedbackResponse.LevelUp(rs.getString("level_up_from"), rs.getString("level_up_to")));
        });
        return rows.isEmpty() ? AiFeedbackResponse.pending() : rows.get(0);
    }

    private static Integer integer(Object o) {
        return o == null ? null : ((Number) o).intValue();
    }

    private static String text(JsonNode details, String field) {
        if (details == null || details.path(field).isMissingNode() || details.path(field).isNull()) {
            return null;
        }
        String s = details.path(field).asString("");
        return s.isBlank() ? null : s;
    }

    private static List<AiFeedbackResponse.NewWord> newWords(JsonNode details) {
        List<AiFeedbackResponse.NewWord> out = new ArrayList<>();
        if (details != null && details.path("new_words").isArray()) {
            details.path("new_words").forEach(n -> out.add(new AiFeedbackResponse.NewWord(n.path("word").asString(""), n.path("meaning_vi").asString(""), n.path("example").asString(""))));
        }
        return out;
    }

    private static List<AiFeedbackResponse.RecurringError> recurring(JsonNode details) {
        List<AiFeedbackResponse.RecurringError> out = new ArrayList<>();
        if (details != null && details.path("recurring_errors").isArray()) {
            details.path("recurring_errors").forEach(n -> out.add(new AiFeedbackResponse.RecurringError(n.path("type").asString(""), n.path("example").asString(""), n.path("tip_vi").asString(""))));
        }
        return out;
    }

    private static List<String> strings(JsonNode details, String field) {
        List<String> out = new ArrayList<>();
        if (details != null && details.path(field).isArray()) {
            details.path(field).forEach(n -> out.add(n.asString("")));
        }
        return out;
    }

    private static List<AiFeedbackResponse.Error> errors(JsonNode details) {
        List<AiFeedbackResponse.Error> out = new ArrayList<>();
        if (details != null && details.path("errors").isArray()) {
            details.path("errors").forEach(n -> out.add(new AiFeedbackResponse.Error(n.path("original").asString(""),
                    n.path("corrected").asString(null), n.path("explanation_vi").asString(null))));
        }
        return out;
    }
}
