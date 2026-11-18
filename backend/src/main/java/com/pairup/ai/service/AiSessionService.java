package com.pairup.ai.service;

import com.pairup.activity.UserActivity;
import com.pairup.ai.dto.AiSessionDetailResponse;
import com.pairup.ai.dto.AiSessionPageResponse;
import com.pairup.ai.dto.AiSessionResponse;
import com.pairup.ai.dto.AiTurnResponse;
import com.pairup.ai.dto.ResumeSessionRequest;
import com.pairup.ai.dto.StartSessionRequest;
import com.pairup.ai.dto.StartedSessionResponse;
import com.pairup.common.error.ApiException;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import com.pairup.progress.service.PracticeService;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Vòng đời một buổi luyện với gia sư AI: bắt đầu, kết thúc, xem lịch sử, xem lại, xóa; cùng việc tự đóng buổi bị bỏ quên.
 *
 * <b>Trạng thái.</b> ACTIVE (đang luyện) &rarr; ENDED (người học bấm kết thúc) hoặc ABANDONED (server đóng vì không hoạt động quá
 * {@code pairup.ai.session-idle-timeout}, hoặc tài khoản bị khóa). Mỗi người chỉ có tối đa MỘT buổi ACTIVE, và khi đang ACTIVE thì
 * người đó "bận" với ghép cặp và cuộc gọi bạn (xem {@link UserActivity#isBusy}).
 *
 * <b>Chống hai buổi cùng lúc.</b> Bắt đầu buổi giữ KHÓA NGƯỜI DÙNG ({@link UserActivity#lock}, cùng khóa mà vào hàng đợi ghép và tạo cuộc gọi dùng)
 * rồi mới kiểm tra "rảnh" và ghi, nên hai yêu cầu cùng lúc, hoặc một yêu cầu AI với một cuộc gọi tới đúng lúc, xếp hàng qua khóa này. Chỉ mục duy nhất
 * một phần {@code ux_ai_session_active} (V21) là lưới an toàn cuối cùng. Cố ý KHÔNG dùng khóa Redis có hạn sống như đặc tả ban đầu: nó có thể hết hạn
 * trong lúc buổi vẫn chạy, còn dòng ACTIVE trong CSDL thì luôn đúng.
 *
 * <b>Xóa buổi</b> là xóa MỀM: đặt {@code deleted_at} và xóa nội dung hội thoại (câu nói, lời đáp, thẻ sửa lỗi) của các lượt; dòng buổi vẫn giữ để thống kê
 * tiến độ không bị đổi khi người dùng xóa (số phút và điều kiện lên trình độ tính từ các buổi). Phần chữ của nhận xét cũng bị xóa, điểm giữ lại.
 */
@Service
public class AiSessionService {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 50;

    private static final Set<String> CORRECTION_MODES = Set.of("IMMEDIATE", "END");
    private static final String DEFAULT_CORRECTION_MODE = "END";

    /** Gom số lượt và số giây nói của một buổi từ các lượt đã ghi, dùng khi đóng buổi (kết thúc hoặc bỏ quên). */
    private static final String CLOSE_COUNTS = """
            turn_count = (SELECT count(*) FROM ai_turn t WHERE t.session_id = s.id),
            speaking_seconds = COALESCE((SELECT CAST(round(sum(t.speaking_seconds)) AS integer) FROM ai_turn t WHERE t.session_id = s.id), 0)""";

    private static final String SELECT_SESSION = """
            SELECT s.id, s.scenario_id, sc.title, s.scenario_level, s.counts_for_level, s.mode, s.correction_mode, s.status,
                   s.started_at, s.ended_at, s.speaking_seconds, s.turn_count, s.resumed_from_id
              FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id""";

    private static final RowMapper<AiSessionResponse> SESSION_MAPPER = (rs, i) -> new AiSessionResponse(
            rs.getObject("id", UUID.class), rs.getString("scenario_id"), rs.getString("title"), rs.getString("scenario_level"),
            rs.getBoolean("counts_for_level"), rs.getString("mode"), rs.getString("correction_mode"), rs.getString("status"),
            rs.getTimestamp("started_at").toInstant(), instant(rs, "ended_at"), rs.getInt("speaking_seconds"), rs.getInt("turn_count"),
            rs.getObject("resumed_from_id", UUID.class));

    private final NamedParameterJdbcTemplate jdbc;
    private final UserActivity activity;
    private final AiQuota quota;
    private final JsonMapper json;
    private final OutboxService outbox;
    private final PracticeService practice;
    private final Duration idleTimeout;

    public AiSessionService(NamedParameterJdbcTemplate jdbc, UserActivity activity, AiQuota quota, JsonMapper json,
                            OutboxService outbox, PracticeService practice,
                            @Value("${pairup.ai.session-idle-timeout:PT30M}") Duration idleTimeout) {
        this.jdbc = jdbc;
        this.activity = activity;
        this.quota = quota;
        this.json = json;
        this.outbox = outbox;
        this.practice = practice;
        this.idleTimeout = idleTimeout;
    }

    /**
     * BẮT ĐẦU BUỔI. Thứ tự kiểm tra (mỗi bước là một lỗi riêng, app xử lý theo {@code code}):
     * 1. Dữ liệu gửi lên hợp lệ (400): có chủ đề, {@code correctionMode} là IMMEDIATE hoặc END, {@code mode} là TURN (HANDSFREE chưa hỗ trợ).
     * 2. Giữ khóa người dùng. Đang có buổi AI chạy thì 409 AI_SESSION_ACTIVE; đang chờ ghép, nói với người lạ hoặc gọi bạn thì 409 USER_BUSY.
     * 3. Chủ đề tồn tại và đang hiện (404 SCENARIO_NOT_FOUND).
     * 4. Còn hạn mức hôm nay (429 AI_QUOTA_EXCEEDED). Chỉ trừ hạn mức khi mọi bước trên đã qua, và tự trả lại nếu bước ghi bên dưới hỏng.
     * 5. Ghi buổi. {@code counts_for_level} = mức chủ đề bằng hoặc cao hơn trình độ HIỆN TẠI của người dùng (A1 &lt; ... &lt; C2 so sánh chuỗi được).
     */
    @Transactional
    public StartedSessionResponse start(Long me, StartSessionRequest request) {
        if (request == null || request.scenario() == null || request.scenario().isBlank()) {
            throw badRequest("VALIDATION_ERROR", "Thiếu mã chủ đề (scenario)");
        }
        String scenarioId = request.scenario().trim();
        String correctionMode = request.correctionMode() == null || request.correctionMode().isBlank()
                ? DEFAULT_CORRECTION_MODE : request.correctionMode().trim().toUpperCase(Locale.ROOT);
        if (!CORRECTION_MODES.contains(correctionMode)) {
            throw badRequest("VALIDATION_ERROR", "correctionMode chỉ nhận IMMEDIATE hoặc END");
        }
        String mode = request.mode() == null || request.mode().isBlank() ? "TURN" : request.mode().trim().toUpperCase(Locale.ROOT);
        if ("HANDSFREE".equals(mode)) {
            throw badRequest("MODE_NOT_SUPPORTED", "Chế độ rảnh tay (HANDSFREE) chưa được hỗ trợ");
        }
        if (!"TURN".equals(mode)) {
            throw badRequest("VALIDATION_ERROR", "mode chỉ nhận TURN hoặc HANDSFREE");
        }

        activity.lock(me);
        requireFree(me);
        return create(me, scenarioId, correctionMode, mode, null, null);
    }

    /** Đang có buổi AI chạy (409 AI_SESSION_ACTIVE) hoặc đang bận ghép cặp, nói với người lạ, gọi bạn (409 USER_BUSY). Gọi SAU khi đã giữ khóa người dùng. */
    private void requireFree(Long me) {
        if (activity.isInAiSession(me)) {
            throw new ApiException(HttpStatus.CONFLICT, "AI_SESSION_ACTIVE",
                    "Bạn đang có một buổi luyện với gia sư AI chưa kết thúc; kết thúc buổi đó trước khi bắt đầu buổi mới");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (activity.isBusy(me, now)) {
            throw new ApiException(HttpStatus.CONFLICT, "USER_BUSY",
                    "Bạn đang bận (đang tìm bạn luyện, đang nói với người khác hoặc đang trong một cuộc gọi); kết thúc việc đó trước khi luyện với AI");
        }
    }

    /**
     * Phần chung của bắt đầu mới và tiếp tục: chủ đề tồn tại và đang hiện (404), còn hạn mức (429, trừ hạn mức SAU các kiểm tra khác và tự trả lại nếu bước ghi hỏng), rồi ghi buổi.
     * {@code resumedFrom} và {@code openingLine} chỉ có khi tiếp tục buổi cũ (câu mở đầu riêng được ghi vào {@code ai_session.opening_line}).
     */
    private StartedSessionResponse create(Long me, String scenarioId, String correctionMode, String mode, UUID resumedFrom, String openingLine) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        ScenarioRow scenario = jdbc.query("""
                SELECT id, title, level, opening_line,
                       ARRAY(SELECT e FROM jsonb_array_elements_text(suggested_phrases) WITH ORDINALITY AS t(e, n) ORDER BY n) AS phrases
                  FROM scenario WHERE id = :id AND active""",
                new MapSqlParameterSource("id", scenarioId), AiSessionService::toScenario).stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SCENARIO_NOT_FOUND", "Không tìm thấy chủ đề này"));
        String userLevel = jdbc.queryForObject("SELECT level FROM users WHERE id = :id", new MapSqlParameterSource("id", me), String.class);

        if (!quota.tryConsume(me)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_QUOTA_EXCEEDED",
                    "Bạn đã dùng hết " + quota.limit() + " buổi luyện với AI hôm nay; mai luyện tiếp nhé");
        }

        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, started_at, resumed_from_id, opening_line)
                    VALUES (:id, :me, :scenario, :scenarioLevel, :userLevel, :counts, :mode, :correctionMode, :now, :resumedFrom, :openingLine)""",
                    new MapSqlParameterSource().addValue("id", id).addValue("me", me).addValue("scenario", scenario.id())
                            .addValue("scenarioLevel", scenario.level()).addValue("userLevel", userLevel)
                            .addValue("counts", scenario.level().compareTo(userLevel) >= 0).addValue("mode", mode)
                            .addValue("correctionMode", correctionMode).addValue("now", Timestamp.from(now))
                            .addValue("resumedFrom", resumedFrom).addValue("openingLine", openingLine));
        } catch (DuplicateKeyException e) {
            // lưới an toàn: chỉ mục duy nhất ux_ai_session_active bắt được trường hợp kiểm tra ở trên bị lọt (không nên xảy ra khi đã giữ khóa)
            throw new ApiException(HttpStatus.CONFLICT, "AI_SESSION_ACTIVE", "Bạn đang có một buổi luyện với gia sư AI chưa kết thúc");
        }
        return new StartedSessionResponse(load(id, me).orElseThrow(), openingLine != null ? openingLine : scenario.openingLine(), scenario.phrases(), quota.remaining(me));
    }

    /** Lời chào mở đầu buổi tiếp tục (tiếng Anh, vì gia sư và người học nói tiếng Anh). */
    static final String WELCOME_BACK = "Welcome back! Let's pick up where we left off.";

    /**
     * TIẾP TỤC BUỔI CŨ ({@code POST /api/ai/sessions/{id}/resume}): tạo một buổi MỚI cùng chủ đề, ghi {@code resumed_from_id}, và gia sư nhớ ngữ cảnh: các lượt cuối của buổi cũ được
     * đưa vào lịch sử hội thoại gửi mô hình ({@code AiChatWorker}). Buổi cũ giữ nguyên (đã chấm điểm, đã cộng phút, đã xét nâng trình độ), nên KHÔNG mở lại buổi cũ để không tính hai lần;
     * buổi mới là một buổi riêng: có điểm, nhận xét và phút luyện riêng (chỉ tính các lượt NÓI MỚI), và TRỪ HẠN MỨC như một buổi mới.
     *
     * Điều kiện (mỗi lỗi một mã riêng): dữ liệu hợp lệ ({@code correctionMode} nếu có phải là IMMEDIATE hoặc END; bỏ trống = giữ của buổi cũ); rảnh (409 AI_SESSION_ACTIVE, 409 USER_BUSY, như bắt đầu mới);
     * buổi cũ là của mình, chưa xóa (404 SESSION_NOT_FOUND); có ít nhất một lượt nói còn nội dung (409 NOTHING_TO_RESUME); chưa được tiếp tục bởi một buổi chưa xóa khác (409 ALREADY_RESUMED:
     * hãy tiếp tục buổi mới nhất, mỗi buổi chỉ nối thành một chuỗi, không rẽ nhánh); chủ đề còn hiện (404 SCENARIO_NOT_FOUND); còn hạn mức (429 AI_QUOTA_EXCEEDED).
     * Buổi cũ ENDED hoặc ABANDONED đều tiếp tục được (ACTIVE thì đã bị 409 AI_SESSION_ACTIVE vì đang là buổi chạy của mình).
     *
     * Câu mở đầu trả về là "Welcome back! Let's pick up where we left off." nối với câu cuối gia sư đã nói ở buổi cũ (nếu lượt cuối có lời đáp), để người học trả lời tiếp đúng chỗ.
     */
    @Transactional
    public StartedSessionResponse resume(Long me, UUID previousId, ResumeSessionRequest request) {
        String correctionMode = null;
        if (request != null && request.correctionMode() != null && !request.correctionMode().isBlank()) {
            correctionMode = request.correctionMode().trim().toUpperCase(Locale.ROOT);
            if (!CORRECTION_MODES.contains(correctionMode)) {
                throw badRequest("VALIDATION_ERROR", "correctionMode chỉ nhận IMMEDIATE hoặc END");
            }
        }
        activity.lock(me);
        requireFree(me);
        Resumable old = jdbc.query("""
                SELECT s.scenario_id, s.correction_mode,
                       (SELECT count(*) FROM ai_turn t WHERE t.session_id = s.id AND t.learner_text IS NOT NULL) AS turns,
                       (SELECT t.ai_reply FROM ai_turn t WHERE t.session_id = s.id ORDER BY t.turn_index DESC LIMIT 1) AS last_reply,
                       EXISTS (SELECT 1 FROM ai_session r WHERE r.resumed_from_id = s.id AND r.deleted_at IS NULL) AS resumed
                  FROM ai_session s WHERE s.id = :id AND s.user_id = :me AND s.deleted_at IS NULL""",
                new MapSqlParameterSource("id", previousId).addValue("me", me),
                (rs, i) -> new Resumable(rs.getString("scenario_id"), rs.getString("correction_mode"), rs.getInt("turns"), rs.getString("last_reply"), rs.getBoolean("resumed")))
                .stream().findFirst().orElseThrow(AiSessionService::notFound);
        if (old.turns() == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "NOTHING_TO_RESUME", "Buổi này chưa có lượt nói nào để tiếp tục; hãy bắt đầu một buổi mới");
        }
        if (old.resumed()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_RESUMED", "Buổi này đã được tiếp tục bằng một buổi khác; hãy tiếp tục buổi mới nhất");
        }
        String lastReply = old.lastReply() == null ? "" : old.lastReply().replaceAll("\\s+", " ").strip();
        String opening = lastReply.isEmpty() ? WELCOME_BACK : WELCOME_BACK + " " + lastReply;
        return create(me, old.scenarioId(), correctionMode != null ? correctionMode : old.correctionMode(), "TURN", previousId, opening);
    }

    private record Resumable(String scenarioId, String correctionMode, int turns, String lastReply, boolean resumed) {
    }

    /**
     * KẾT THÚC BUỔI của chính mình. Đóng buổi ACTIVE thành ENDED, chốt số lượt và số giây nói từ các lượt đã ghi. Gọi lại khi đã ENDED thì trả đúng buổi đó,
     * không đổi gì (app bấm lặp hoặc mạng chập chờn vẫn an toàn). Buổi đã ABANDONED thì 409 SESSION_ABANDONED. Không phải buổi của mình, đã xóa, hoặc không có thì 404.
     *
     * Chỉ ở LẦN ĐẦU đóng buổi (câu UPDATE thật sự đổi trạng thái), trong CÙNG giao dịch: (1) xếp việc chấm điểm vào ai.feedback qua outbox (buổi chưa lưu thì việc cũng không có),
     * (2) ghi thời gian nói vào mục tiêu hôm nay và chuỗi ngày ({@link PracticeService#record}, tính theo mã buổi nên không cộng hai lần).
     * Hai việc này KHÔNG chờ chấm điểm: AI chậm hoặc hỏng không làm mất phút luyện của người dùng.
     */
    @Transactional
    public AiSessionResponse end(Long me, UUID sessionId) {
        int closed = jdbc.update("UPDATE ai_session s SET status = 'ENDED', ended_at = now(), " + CLOSE_COUNTS
                        + " WHERE s.id = :id AND s.user_id = :me AND s.status = 'ACTIVE' AND s.deleted_at IS NULL",
                new MapSqlParameterSource("id", sessionId).addValue("me", me));
        AiSessionResponse session = load(sessionId, me).orElseThrow(AiSessionService::notFound);
        if (closed == 0 && "ABANDONED".equals(session.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ABANDONED", "Buổi này đã tự đóng vì không hoạt động quá lâu");
        }
        if (closed == 1) {
            outbox.enqueue(Queues.AI_FEEDBACK, Map.of("sessionId", sessionId.toString()));
            practice.record(new PracticeService.Practice(me, PracticeService.Kind.AI, session.scenarioTitle(), null,
                    session.speakingSeconds(), session.endedAt(), sessionId.toString()));
        }
        return session;
    }

    /**
     * Một trang lịch sử, mới nhất trước. Lấy {@code limit + 1} dòng để biết còn trang cũ hơn không mà không phải đếm. {@code before} rỗng là trang đầu,
     * có giá trị là các buổi bắt đầu TRƯỚC mốc đó. Một người chỉ có một buổi ACTIVE và nó luôn là buổi mới nhất, nên mốc "nhỏ hơn" không bỏ sót dòng nào.
     */
    @Transactional(readOnly = true)
    public AiSessionPageResponse list(Long me, Instant before, Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw badRequest("VALIDATION_ERROR", "limit từ 1 đến " + MAX_LIMIT);
        }
        MapSqlParameterSource params = new MapSqlParameterSource("me", me).addValue("size", size + 1);
        String cursor = "";
        if (before != null) {
            cursor = " AND s.started_at < :before";
            params.addValue("before", Timestamp.from(before));
        }
        List<AiSessionResponse> rows = jdbc.query(SELECT_SESSION + " WHERE s.user_id = :me AND s.deleted_at IS NULL" + cursor
                + " ORDER BY s.started_at DESC LIMIT :size", params, SESSION_MAPPER);
        boolean hasMore = rows.size() > size;
        return new AiSessionPageResponse(rows.stream().limit(size).toList(), hasMore);
    }

    /** Xem lại một buổi: thông tin buổi và các lượt hội thoại theo thứ tự. 404 nếu không phải buổi của mình, đã xóa hoặc không có. */
    @Transactional(readOnly = true)
    public AiSessionDetailResponse detail(Long me, UUID sessionId) {
        AiSessionResponse session = load(sessionId, me).orElseThrow(AiSessionService::notFound);
        List<AiTurnResponse> turns = jdbc.query("""
                SELECT turn_index, learner_text, ai_reply, CAST(correction AS text) AS correction
                  FROM ai_turn WHERE session_id = :id ORDER BY turn_index""",
                new MapSqlParameterSource("id", sessionId),
                (rs, i) -> new AiTurnResponse(rs.getInt("turn_index"), rs.getString("learner_text"), rs.getString("ai_reply"), parse(rs.getString("correction"))));
        return new AiSessionDetailResponse(session, turns);
    }

    /**
     * XÓA BUỔI (mềm, xem mô tả lớp). Buổi đang ACTIVE phải kết thúc trước (409 SESSION_ACTIVE). Xóa lặp lại một buổi đã xóa thì vẫn thành công (idempotent).
     * Không phải buổi của mình hoặc không có thì 404.
     */
    @Transactional
    public void delete(Long me, UUID sessionId) {
        List<Existing> rows = jdbc.query("SELECT status, deleted_at FROM ai_session WHERE id = :id AND user_id = :me",
                new MapSqlParameterSource("id", sessionId).addValue("me", me),
                (rs, i) -> new Existing(rs.getString("status"), rs.getTimestamp("deleted_at") != null));
        if (rows.isEmpty()) {
            throw notFound();
        }
        Existing session = rows.get(0);
        if (session.deleted()) {
            return;
        }
        if ("ACTIVE".equals(session.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ACTIVE", "Hãy kết thúc buổi luyện trước khi xóa");
        }
        jdbc.update("UPDATE ai_session SET deleted_at = now() WHERE id = :id AND user_id = :me AND deleted_at IS NULL",
                new MapSqlParameterSource("id", sessionId).addValue("me", me));
        jdbc.update("UPDATE ai_turn SET learner_text = NULL, ai_reply = NULL, correction = NULL WHERE session_id = :id", new MapSqlParameterSource("id", sessionId));
        // Nhận xét kể lại câu người học nói (danh sách lỗi), nên cũng xóa phần chữ; điểm và xếp loại giữ lại để tiến độ không đổi.
        jdbc.update("UPDATE ai_feedback SET details = NULL WHERE session_id = :id", new MapSqlParameterSource("id", sessionId));
    }

    /**
     * Đóng các buổi ACTIVE không hoạt động quá {@code pairup.ai.session-idle-timeout} (tính từ lượt gần nhất, hoặc từ lúc bắt đầu nếu chưa có lượt):
     * người dùng thoát app mà không bấm kết thúc thì buổi không kẹt mãi và không chặn họ ghép cặp hay nhận cuộc gọi. Trả số buổi đã đóng.
     * Chạy an toàn nhiều bản server cùng lúc (mỗi buổi chỉ được một câu UPDATE đổi trạng thái).
     */
    @Transactional
    public int abandonIdle() {
        return jdbc.update("""
                UPDATE ai_session s SET status = 'ABANDONED', ended_at = now(), """ + CLOSE_COUNTS + """

                 WHERE s.status = 'ACTIVE'
                   AND GREATEST(s.started_at, COALESCE((SELECT max(t.created_at) FROM ai_turn t WHERE t.session_id = s.id), s.started_at))
                       < now() - make_interval(secs => :secs)""",
                new MapSqlParameterSource("secs", (double) idleTimeout.toSeconds()));
    }

    /** Tài khoản bị khóa: đóng buổi đang chạy (gọi trong giao dịch khóa của admin). Trả số buổi đã đóng (0 hoặc 1). */
    @Transactional
    public int onUserBanned(Long userId) {
        return jdbc.update("UPDATE ai_session s SET status = 'ABANDONED', ended_at = now(), " + CLOSE_COUNTS
                + " WHERE s.user_id = :me AND s.status = 'ACTIVE'", new MapSqlParameterSource("me", userId));
    }

    private Optional<AiSessionResponse> load(UUID sessionId, Long me) {
        return jdbc.query(SELECT_SESSION + " WHERE s.id = :id AND s.user_id = :me AND s.deleted_at IS NULL",
                new MapSqlParameterSource("id", sessionId).addValue("me", me), SESSION_MAPPER).stream().findFirst();
    }

    private JsonNode parse(String text) {
        return text == null ? null : json.readTree(text);
    }

    private record Existing(String status, boolean deleted) {
    }

    private record ScenarioRow(String id, String title, String level, String openingLine, List<String> phrases) {
    }

    private static ScenarioRow toScenario(ResultSet rs, int i) throws SQLException {
        Array array = rs.getArray("phrases");
        List<String> phrases = array == null ? List.of() : Arrays.asList((String[]) array.getArray());
        return new ScenarioRow(rs.getString("id"), rs.getString("title"), rs.getString("level"), rs.getString("opening_line"), phrases);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện này");
    }

    private static ApiException badRequest(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }
}
