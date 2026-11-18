package com.pairup.ai.service;

import com.pairup.ai.dto.SayRequest;
import com.pairup.ai.realtime.AiEventPublisher;
import com.pairup.common.error.ApiException;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Hội thoại với gia sư AI trong buổi luyện đang chạy: nhận lượt nói ({@code /app/ai/say}), hủy lượt đang chờ ({@code /app/ai/interrupt}), gợi ý ({@code /app/ai/hint}).
 *
 * <b>Nhận lượt nói.</b> Trong MỘT giao dịch: khóa dòng buổi (hai lượt gửi cùng lúc xếp hàng), kiểm tra, LƯU NGAY lượt nói (reply_status = PENDING, correction_status = PENDING),
 * xếp hai việc vào outbox: ai.chat (gia sư đáp, {@code AiChatWorker}) và ai.correction (kiểm lỗi ngữ pháp, {@code AiCorrectionWorker}); hai việc chạy song song.
 * Lưu ngay (trước khi AI đáp) có nghĩa lời người học không mất nếu AI lỗi, và vẫn được tính vào điểm cuối buổi. Sau khi commit, gửi sự kiện ACK cho người nói
 * (kèm turnIndex và clientTurnId) để app khớp bong bóng chat vừa hiện.
 *
 * Quy tắc (lỗi nào cũng báo về kênh lỗi kèm clientTurnId, kết nối vẫn giữ):
 *  - Dữ liệu hợp lệ (400 VALIDATION_ERROR): có mã buổi, câu nói 1 đến {@value #MAX_TEXT} ký tự, độ tin cậy 0..1, thời gian nói 0..{@value #MAX_SPEAKING_SECONDS} giây, clientTurnId tối đa {@value #MAX_CLIENT_ID} ký tự.
 *  - Buổi là của mình, chưa xóa (404 SESSION_NOT_FOUND) và đang ACTIVE (409 SESSION_NOT_ACTIVE).
 *  - Mỗi buổi chỉ một lượt chờ AI tại một thời điểm (409 TURN_PENDING): người học đợi AI đáp xong (hoặc báo lỗi, hoặc bấm Ngắt) rồi mới nói tiếp. Lượt chờ quá
 *    {@code pairup.ai.turn-pending-timeout} (mặc định 2 phút) coi như hỏng (đánh dấu FAILED) và không chặn nữa, phòng khi một việc bị lạc.
 *  - Giới hạn mỗi buổi: tối đa {@code pairup.ai.max-turns} lượt và {@code pairup.ai.max-duration} kể từ lúc bắt đầu. Chạm giới hạn thì lượt vừa gửi KHÔNG được nhận
 *    và ném {@link AiLimitReachedException} (app nhận sự kiện LIMIT_REACHED, không phải lỗi); buổi vẫn ACTIVE để người học tự kết thúc và nhận nhận xét.
 */
@Service
public class AiConversationService {

    public static final int MAX_TEXT = 1000;
    public static final int MAX_SPEAKING_SECONDS = 600;
    public static final int MAX_CLIENT_ID = 40;
    /** Số mẫu câu tối đa trong một lần gợi ý. */
    public static final int MAX_HINT_PHRASES = 3;

    /** Chạm giới hạn của buổi: không phải lỗi dữ liệu mà là một sự kiện LIMIT_REACHED gửi cho app. {@code reason}: MAX_TURNS hoặc MAX_DURATION. */
    public static class AiLimitReachedException extends RuntimeException {
        private final String reason;

        public AiLimitReachedException(String reason) {
            super("Buổi luyện đã chạm giới hạn: " + reason);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final OutboxService outbox;
    private final AiEventPublisher events;
    private final long pendingTimeoutSeconds;
    private final int maxTurns;
    private final long maxDurationSeconds;
    private final int maxHints;

    public AiConversationService(NamedParameterJdbcTemplate jdbc, OutboxService outbox, AiEventPublisher events,
                                 @Value("${pairup.ai.turn-pending-timeout:PT2M}") Duration pendingTimeout,
                                 @Value("${pairup.ai.max-turns:60}") int maxTurns,
                                 @Value("${pairup.ai.max-duration:PT45M}") Duration maxDuration,
                                 @Value("${pairup.ai.max-hints-per-session:5}") int maxHints) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.events = events;
        this.pendingTimeoutSeconds = pendingTimeout.toSeconds();
        this.maxTurns = Math.max(1, maxTurns);
        this.maxDurationSeconds = maxDuration.toSeconds();
        this.maxHints = Math.max(0, maxHints);
    }

    /** Một dòng buổi đã khóa: trạng thái và đã quá thời lượng tối đa chưa. */
    private record Locked(String status, boolean tooLong) {
    }

    /** Nhận lượt nói; trả số thứ tự lượt trong buổi (từ 0). */
    @Transactional
    public int say(Long me, SayRequest request) {
        if (request == null || request.sessionId() == null) {
            throw badRequest("Thiếu mã buổi luyện (sessionId)");
        }
        String text = request.text() == null ? "" : request.text().strip();
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            throw badRequest("Câu nói phải từ 1 đến " + MAX_TEXT + " ký tự");
        }
        Double stt = request.sttConfidence();
        if (stt != null && (stt.isNaN() || stt < 0 || stt > 1)) {
            throw badRequest("sttConfidence phải từ 0 đến 1");
        }
        Double seconds = request.speakingSeconds();
        if (seconds != null && (seconds.isNaN() || seconds < 0 || seconds > MAX_SPEAKING_SECONDS)) {
            throw badRequest("speakingSeconds phải từ 0 đến " + MAX_SPEAKING_SECONDS);
        }
        String clientTurnId = request.clientTurnId();
        if (clientTurnId != null && clientTurnId.length() > MAX_CLIENT_ID) {
            throw badRequest("clientTurnId tối đa " + MAX_CLIENT_ID + " ký tự");
        }

        UUID sessionId = request.sessionId();
        MapSqlParameterSource p = new MapSqlParameterSource("id", sessionId).addValue("me", me).addValue("maxSecs", (double) maxDurationSeconds);
        Locked session = lockActive(p);

        p.addValue("secs", (double) pendingTimeoutSeconds);
        jdbc.update("UPDATE ai_turn SET reply_status = 'FAILED' WHERE session_id = :id AND reply_status = 'PENDING' AND created_at <= now() - make_interval(secs => :secs)", p);
        Boolean pending = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM ai_turn WHERE session_id = :id AND reply_status = 'PENDING')", p, Boolean.class);
        if (Boolean.TRUE.equals(pending)) {
            throw new ApiException(HttpStatus.CONFLICT, "TURN_PENDING", "Gia sư chưa đáp lượt trước, đợi một chút rồi nói tiếp");
        }

        Integer count = jdbc.queryForObject("SELECT count(*) FROM ai_turn WHERE session_id = :id", p, Integer.class);
        if (count != null && count >= maxTurns) {
            throw new AiLimitReachedException("MAX_TURNS");
        }
        if (session.tooLong()) {
            throw new AiLimitReachedException("MAX_DURATION");
        }

        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(turn_index) + 1, 0) FROM ai_turn WHERE session_id = :id", p, Integer.class);
        int turnIndex = next == null ? 0 : next;
        jdbc.update("""
                INSERT INTO ai_turn (session_id, turn_index, learner_text, stt_confidence, speaking_seconds, reply_status, correction_status)
                VALUES (:id, :turn, :text, :stt, :seconds, 'PENDING', 'PENDING')""",
                p.addValue("turn", turnIndex).addValue("text", text).addValue("stt", stt).addValue("seconds", seconds));

        // ACK chỉ gửi khi đã commit (đăng ký TRƯỚC outbox.enqueue để chạy trước bước "gửi nhanh" của outbox).
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                events.ack(me, sessionId, turnIndex, clientTurnId);
            }
        });
        Map<String, Object> job = Map.of("sessionId", sessionId.toString(), "turnIndex", turnIndex);
        outbox.enqueue(Queues.AI_CHAT, job);
        outbox.enqueue(Queues.AI_CORRECTION, job);
        return turnIndex;
    }

    /**
     * NGẮT: hủy lượt đang chờ gia sư đáp (reply_status PENDING -> CANCELLED). Lời đáp đến muộn của worker bị bỏ (câu UPDATE của worker có điều kiện PENDING nên không ghi,
     * không đẩy sự kiện), người học nói tiếp ngay được. Lời người học vẫn còn và vẫn được kiểm lỗi và chấm điểm. Trả số thứ tự lượt đã hủy, hoặc rỗng nếu không có lượt nào đang chờ
     * (gia sư đã đáp xong, hoặc chưa nói gì): khi đó app chỉ cần dừng đọc câu hiện tại. Lỗi: 404 SESSION_NOT_FOUND, 409 SESSION_NOT_ACTIVE.
     */
    @Transactional
    public Optional<Integer> interrupt(Long me, UUID sessionId) {
        if (sessionId == null) {
            throw badRequest("Thiếu mã buổi luyện (sessionId)");
        }
        MapSqlParameterSource p = new MapSqlParameterSource("id", sessionId).addValue("me", me).addValue("maxSecs", (double) maxDurationSeconds);
        lockActive(p);
        List<Integer> cancelled = jdbc.query("UPDATE ai_turn SET reply_status = 'CANCELLED' WHERE session_id = :id AND reply_status = 'PENDING' RETURNING turn_index", p,
                (rs, i) -> rs.getInt("turn_index"));
        return cancelled.stream().findFirst();
    }

    /** Bối cảnh để gợi ý "tôi nên nói gì?": trình độ, tên tình huống, câu gia sư vừa nói, mẫu câu của kịch bản chưa dùng, và còn được dùng AI không. */
    public record HintContext(String level, String scenarioTitle, String previousAiLine, List<String> unusedPhrases, boolean aiAllowed) {
    }

    /**
     * GỢI Ý "tôi nên nói gì?": kiểm tra buổi (của mình, còn ACTIVE) rồi trả bối cảnh để {@code AiHintService} gọi AI. Mỗi buổi chỉ được dùng AI tối đa
     * {@code pairup.ai.max-hints-per-session} lần (đếm nguyên tử bằng một câu UPDATE có điều kiện, hai lần bấm cùng lúc không vượt được); hết lần thì {@code aiAllowed = false}
     * và chỉ còn mẫu câu của kịch bản: tối đa {@value #MAX_HINT_PHRASES} mẫu mà người học CHƯA dùng trong buổi này (so không phân biệt hoa thường và dấu câu); hết mẫu thì rỗng.
     * Lỗi: 404 SESSION_NOT_FOUND, 409 SESSION_NOT_ACTIVE.
     */
    @Transactional
    public HintContext hintContext(Long me, UUID sessionId) {
        if (sessionId == null) {
            throw badRequest("Thiếu mã buổi luyện (sessionId)");
        }
        MapSqlParameterSource p = new MapSqlParameterSource("id", sessionId).addValue("me", me).addValue("maxHints", maxHints);
        List<String> status = jdbc.query("SELECT status FROM ai_session WHERE id = :id AND user_id = :me AND deleted_at IS NULL", p, (rs, i) -> rs.getString("status"));
        requireActive(status);
        boolean aiAllowed = jdbc.update("UPDATE ai_session SET hint_count = hint_count + 1 WHERE id = :id AND hint_count < :maxHints", p) > 0;
        List<String> phrases = jdbc.query("""
                SELECT e FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id,
                     jsonb_array_elements_text(sc.suggested_phrases) WITH ORDINALITY AS t(e, n)
                 WHERE s.id = :id ORDER BY n""", p, (rs, i) -> rs.getString("e"));
        String said = normalize(String.join(" ", jdbc.query("SELECT learner_text FROM ai_turn WHERE session_id = :id AND learner_text IS NOT NULL ORDER BY turn_index", p,
                (rs, i) -> rs.getString("learner_text"))));
        List<String> unused = new ArrayList<>();
        for (String phrase : phrases) {
            String key = normalize(phrase);
            if (!key.isEmpty() && !said.contains(key)) {
                unused.add(phrase);
            }
            if (unused.size() == MAX_HINT_PHRASES) {
                break;
            }
        }
        return jdbc.query("""
                SELECT s.user_level_at_start, sc.title,
                       COALESCE((SELECT t.ai_reply FROM ai_turn t WHERE t.session_id = s.id AND t.ai_reply IS NOT NULL ORDER BY t.turn_index DESC LIMIT 1), COALESCE(s.opening_line, sc.opening_line)) AS line
                  FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id WHERE s.id = :id""", p,
                (rs, i) -> new HintContext(rs.getString("user_level_at_start"), rs.getString("title"), rs.getString("line"), unused, aiAllowed))
                .stream().findFirst().orElseThrow();
    }

    /** Chữ thường, chỉ giữ chữ và số, các từ cách nhau một dấu cách (để so "I'd like a coffee." với "i d like a coffee"). */
    static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /** Khóa dòng buổi của mình, bắt buộc còn ACTIVE. Tham số {@code p} cần id, me, maxSecs. */
    private Locked lockActive(MapSqlParameterSource p) {
        List<Locked> rows = jdbc.query("""
                SELECT status, started_at <= now() - make_interval(secs => :maxSecs) AS too_long
                  FROM ai_session WHERE id = :id AND user_id = :me AND deleted_at IS NULL FOR UPDATE""", p,
                (rs, i) -> new Locked(rs.getString("status"), rs.getBoolean("too_long")));
        requireActive(rows.stream().map(Locked::status).toList());
        return rows.get(0);
    }

    private static void requireActive(List<String> status) {
        if (status.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện này");
        }
        if (!"ACTIVE".equals(status.get(0))) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ACTIVE", "Buổi luyện đã kết thúc, không nói thêm được");
        }
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
