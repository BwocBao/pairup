package com.pairup.ai.service;

import com.pairup.ai.dto.AiMemoryResponse;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bộ nhớ gia sư (memory.v1): người dùng xem và xóa ({@code GET, DELETE /api/ai/memory}), và xếp việc cập nhật sau mỗi buổi có nhận xét ({@link #schedule}, worker ai.memory làm).
 * Bộ nhớ chỉ là tóm tắt văn bản gắn vào lời dặn của gia sư (không phải RAG). Tắt "Cho AI nhớ buổi trước" thì worker không chạy và gia sư không nhận bộ nhớ.
 */
@Service
public class AiMemoryService {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() { };

    private final NamedParameterJdbcTemplate jdbc;
    private final OutboxService outbox;
    private final JsonMapper json;

    public AiMemoryService(NamedParameterJdbcTemplate jdbc, OutboxService outbox, JsonMapper json) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.json = json;
    }

    /** Xếp việc ai.memory cho một buổi đã có nhận xét OK (qua hộp thư đi, cùng giao dịch của người gọi hoặc giao dịch mới). */
    @Transactional
    public void schedule(UUID sessionId) {
        outbox.enqueue(Queues.AI_MEMORY, Map.of("sessionId", sessionId.toString()));
    }

    @Transactional(readOnly = true)
    public AiMemoryResponse get(Long me) {
        MapSqlParameterSource p = new MapSqlParameterSource("me", me);
        boolean enabled = Boolean.TRUE.equals(jdbc.queryForObject("SELECT COALESCE((SELECT ai_memory_enabled FROM user_preference WHERE user_id = :me), TRUE)", p, Boolean.class));
        return jdbc.query("""
                SELECT summary, CAST(frequent_errors AS text) AS fe, CAST(vocab_to_review AS text) AS vr, CAST(interests AS text) AS it, updated_at
                  FROM ai_memory WHERE user_id = :me""", p,
                (rs, i) -> new AiMemoryResponse(enabled, rs.getString("summary"), list(rs.getString("fe")), list(rs.getString("vr")), list(rs.getString("it")),
                        ((Timestamp) rs.getTimestamp("updated_at")).toInstant()))
                .stream().findFirst().orElse(new AiMemoryResponse(enabled, null, List.of(), List.of(), List.of(), null));
    }

    /** Xóa bộ nhớ của mình. Lặp lại an toàn (không có gì để xóa cũng không lỗi). */
    @Transactional
    public void delete(Long me) {
        jdbc.update("DELETE FROM ai_memory WHERE user_id = :me", new MapSqlParameterSource("me", me));
    }

    private List<String> list(String jsonText) {
        return jsonText == null ? List.of() : json.readValue(jsonText, STRINGS);
    }
}
