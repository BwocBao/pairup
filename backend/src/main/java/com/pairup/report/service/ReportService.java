package com.pairup.report.service;

import com.pairup.call.entity.CallSession;
import com.pairup.call.repository.CallSessionRepository;
import com.pairup.chat.entity.Conversation;
import com.pairup.chat.service.ConversationService;
import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.match.entity.MatchSession;
import com.pairup.match.repository.MatchSessionRepository;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import com.pairup.report.dto.ReportRequest;
import com.pairup.report.dto.ReportResponse;
import com.pairup.report.repository.ReportRepository;
import com.pairup.report.triage.MlSettings;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Người dùng BÁO CÁO người kia (xúc phạm, quấy rối, spam...). Báo cáo nằm trong hàng chờ để quản trị viên xử lý ở Module 7; điểm AI ở Module 8.
 *
 * QUY TẮC
 *  - Nhắm vào ĐÚNG MỘT nơi: một buổi ghép cặp (sessionId) hoặc một cuộc trò chuyện (conversationId). Mình phải thuộc về nơi đó, không thì 404
 *    (không lộ nó có tồn tại). Người bị báo cáo luôn là NGƯỜI KIA, không nhận từ app, nên không báo cáo hộ người thứ ba được.
 *  - Mỗi người báo cáo một buổi một lần và một cuộc trò chuyện một lần (409 ALREADY_REPORTED nếu lặp lại); hai máy cùng bấm cũng chỉ ra một báo cáo.
 *  - Giới hạn số báo cáo mỗi người mỗi giờ, chống dùng báo cáo để làm phiền người khác.
 *  - Báo cáo KHÔNG tự chặn người kia và người kia KHÔNG được thông báo. Muốn chặn thì gọi API chặn riêng.
 */
@Service
public class ReportService {

    private static final Set<String> REASONS = Set.of("INSULT", "HARASSMENT", "SPAM", "OTHER");
    private static final int MAX_DESCRIPTION = 500;

    private final ReportRepository reports;
    private final MatchSessionRepository matches;
    private final CallSessionRepository callSessions;
    private final ConversationService conversationService;
    private final RateLimiter rateLimiter;
    private final OutboxService outbox;
    private final MlSettings ml;

    @Value("${pairup.rate-limit.report-per-hour:10}") private int perHour;

    public ReportService(ReportRepository reports, MatchSessionRepository matches, CallSessionRepository callSessions,
                         ConversationService conversationService, RateLimiter rateLimiter, OutboxService outbox, MlSettings ml) {
        this.reports = reports;
        this.matches = matches;
        this.callSessions = callSessions;
        this.conversationService = conversationService;
        this.rateLimiter = rateLimiter;
        this.outbox = outbox;
        this.ml = ml;
    }

    /**
     * TẠO BÁO CÁO (lõi của POST /api/reports). Các bước:
     * 1. Kiểm tra hình thức: đúng một trong sessionId / conversationId, lý do thuộc 4 giá trị cho phép, mô tả tối đa 500 ký tự (rỗng coi như không có).
     * 2. Giới hạn tần suất theo NGƯỜI BÁO CÁO (mặc định 10 báo cáo mỗi giờ), quá thì 429.
     * 3. Xác định nơi báo cáo và NGƯỜI BỊ BÁO CÁO. Người bị báo cáo luôn tính từ phía server (peerOf), không lấy từ app:
     *    - sessionId: buổi ghép cặp phải có mình tham gia, và phải có phòng gọi đã mở (không thì 404 SESSION_NOT_FOUND);
     *    - conversationId: mình phải là thành viên cuộc trò chuyện (không thì 404). Đây là đường dùng cho chat và cuộc gọi bạn bè.
     * 4. Ghi bằng câu INSERT "thêm nếu chưa có" (xem ReportRepository): lặp lại hoặc hai máy bấm cùng lúc thì không thêm dòng nào,
     *    và ta trả 409 ALREADY_REPORTED. Không có UPDATE hay thông báo nào gửi cho người kia.
     * Trạng thái ban đầu luôn là PENDING; admin xử lý sau ở web admin (AdminReportService: xác nhận vi phạm hoặc bỏ qua).
     */
    @Transactional
    public ReportResponse create(Long me, ReportRequest req) {
        if (req == null || (req.sessionId() == null) == (req.conversationId() == null)) {
            throw invalid("Gửi đúng một trong hai: sessionId hoặc conversationId");
        }
        if (req.reason() == null || !REASONS.contains(req.reason())) {
            throw invalid("reason phải là INSULT, HARASSMENT, SPAM hoặc OTHER");
        }
        String description = req.description() == null ? null : req.description().strip();
        if (description != null && description.length() > MAX_DESCRIPTION) {
            throw invalid("Mô tả tối đa " + MAX_DESCRIPTION + " ký tự");
        }
        if (description != null && description.isEmpty()) {
            description = null;
        }
        rateLimiter.check("rl:report:user:" + me, perHour, Duration.ofHours(1));

        List<Long> created;
        if (req.sessionId() != null) {
            MatchSession s = matches.findById(req.sessionId()).filter(x -> x.isParticipant(me))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện"));
            CallSession room = callSessions.findByMatchSessionId(s.getId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện"));
            created = reports.insertForSession(me, s.peerOf(me), room.getId(), req.reason(), description);
        } else {
            Conversation c = conversationService.requireMember(me, req.conversationId());
            created = reports.insertForConversation(me, c.peerOf(me), c.getId(), req.reason(), description);
            // Chấm điểm độc hại bằng ml-service (việc nền, báo cáo vẫn vào hàng chờ dù chấm lỗi). Chỉ báo cáo theo cuộc trò chuyện có tin chữ để chấm;
            // báo cáo theo buổi ghép cặp (gọi tiếng) thì ai_status giữ NONE. Việc nằm trong cùng giao dịch với báo cáo (hộp thư đi), nên không mất và không có việc ma.
            if (!created.isEmpty() && ml.enabled()) {
                reports.markTriagePending(created.get(0));
                outbox.enqueue(Queues.REPORT_TRIAGE, Map.of("reportId", created.get(0)));
            }
        }
        if (created.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_REPORTED", "Bạn đã báo cáo rồi");
        }
        return new ReportResponse(created.get(0), "PENDING");
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
