package com.pairup.ai.service;

import com.pairup.ai.dto.SayRequest;
import com.pairup.ai.realtime.AiEventPublisher;
import com.pairup.common.error.ApiException;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import java.util.List;
import java.util.Map;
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
 * Nhận một LƯỢT NÓI của người học trong buổi luyện đang chạy (khung WebSocket {@code /app/ai/say}) và xếp việc cho gia sư đáp.
 *
 * Trong MỘT giao dịch: khóa dòng buổi (hai lượt gửi cùng lúc xếp hàng), kiểm tra, LƯU NGAY lượt nói (reply_status = PENDING), xếp việc ai.chat vào outbox.
 * Lưu ngay (trước khi AI đáp) có nghĩa lời người học không mất nếu AI lỗi, và vẫn được tính vào điểm cuối buổi. Worker {@code AiChatWorker} chỉ điền lời đáp.
 * Sau khi commit, gửi sự kiện ACK cho người nói (kèm turnIndex và clientTurnId) để app khớp bong bóng chat vừa hiện.
 *
 * Quy tắc (lỗi nào cũng báo về kênh lỗi kèm clientTurnId, kết nối vẫn giữ):
 *  - Dữ liệu hợp lệ (400 VALIDATION_ERROR): có mã buổi, câu nói 1 đến {@value #MAX_TEXT} ký tự, độ tin cậy 0..1, thời gian nói 0..{@value #MAX_SPEAKING_SECONDS} giây, clientTurnId tối đa {@value #MAX_CLIENT_ID} ký tự.
 *  - Buổi là của mình, chưa xóa (404 SESSION_NOT_FOUND) và đang ACTIVE (409 SESSION_NOT_ACTIVE).
 *  - Mỗi buổi chỉ một lượt chờ AI tại một thời điểm (409 TURN_PENDING): người học đợi AI đáp xong (hoặc báo lỗi) rồi mới nói tiếp. Lượt chờ quá
 *    {@code pairup.ai.turn-pending-timeout} (mặc định 2 phút) coi như hỏng (đánh dấu FAILED) và không chặn nữa, phòng khi một việc bị lạc.
 */
@Service
public class AiConversationService {

    public static final int MAX_TEXT = 1000;
    public static final int MAX_SPEAKING_SECONDS = 600;
    public static final int MAX_CLIENT_ID = 40;

    private final NamedParameterJdbcTemplate jdbc;
    private final OutboxService outbox;
    private final AiEventPublisher events;
    private final long pendingTimeoutSeconds;

    public AiConversationService(NamedParameterJdbcTemplate jdbc, OutboxService outbox, AiEventPublisher events,
                                 @Value("${pairup.ai.turn-pending-timeout:PT2M}") java.time.Duration pendingTimeout) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.events = events;
        this.pendingTimeoutSeconds = pendingTimeout.toSeconds();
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
        MapSqlParameterSource p = new MapSqlParameterSource("id", sessionId).addValue("me", me);
        // Khóa dòng buổi: hai lượt gửi gần như cùng lúc xếp hàng ở đây, nên "mỗi buổi một lượt chờ" và số thứ tự lượt không bao giờ bị trùng.
        List<String> status = jdbc.query("SELECT status FROM ai_session WHERE id = :id AND user_id = :me AND deleted_at IS NULL FOR UPDATE", p,
                (rs, i) -> rs.getString("status"));
        if (status.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện này");
        }
        if (!"ACTIVE".equals(status.get(0))) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ACTIVE", "Buổi luyện đã kết thúc, không nói thêm được");
        }

        p.addValue("secs", (double) pendingTimeoutSeconds);
        jdbc.update("UPDATE ai_turn SET reply_status = 'FAILED' WHERE session_id = :id AND reply_status = 'PENDING' AND created_at <= now() - make_interval(secs => :secs)", p);
        Boolean pending = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM ai_turn WHERE session_id = :id AND reply_status = 'PENDING')", p, Boolean.class);
        if (Boolean.TRUE.equals(pending)) {
            throw new ApiException(HttpStatus.CONFLICT, "TURN_PENDING", "Gia sư chưa đáp lượt trước, đợi một chút rồi nói tiếp");
        }

        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(turn_index) + 1, 0) FROM ai_turn WHERE session_id = :id", p, Integer.class);
        int turnIndex = next == null ? 0 : next;
        jdbc.update("""
                INSERT INTO ai_turn (session_id, turn_index, learner_text, stt_confidence, speaking_seconds, reply_status)
                VALUES (:id, :turn, :text, :stt, :seconds, 'PENDING')""",
                p.addValue("turn", turnIndex).addValue("text", text).addValue("stt", stt).addValue("seconds", seconds));

        // ACK chỉ gửi khi đã commit (đăng ký TRƯỚC outbox.enqueue để chạy trước bước "gửi nhanh" của outbox).
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                events.ack(me, sessionId, turnIndex, clientTurnId);
            }
        });
        outbox.enqueue(Queues.AI_CHAT, Map.of("sessionId", sessionId.toString(), "turnIndex", turnIndex));
        return turnIndex;
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
