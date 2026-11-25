package com.pairup.admin.report;

import com.pairup.admin.audit.AdminAuditService;
import com.pairup.admin.report.dto.AdminReportDetailResponse;
import com.pairup.admin.report.dto.AdminReportPageResponse;
import com.pairup.admin.report.dto.AdminReportSummaryResponse;
import com.pairup.admin.report.dto.AdminRetriageResponse;
import com.pairup.admin.user.AdminUserService;
import com.pairup.common.error.ApiException;
import com.pairup.messaging.OutboxService;
import com.pairup.messaging.Queues;
import com.pairup.report.triage.MlSettings;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xử lý báo cáo của người dùng ở trang admin.
 *
 * LUỒNG: danh sách ưu tiên (báo cáo chờ, người bị nhiều người khác nhau báo cáo nhất lên đầu) → mở chi tiết đọc đoạn chat → XÁC NHẬN VI PHẠM (tùy chọn khóa luôn
 * người bị báo cáo) hoặc BỎ QUA. Quyết định chỉ AI gợi ý (cột ai_*, do ReportTriageWorker điền khi bật ml-service), admin là người quyết.
 * Báo cáo chấm điểm AI lỗi (FAILED) hoặc chưa được chấm (NONE) chấm lại được: {@link #retriage} (một báo cáo) và {@link #retriageFailed} (tất cả báo cáo lỗi).
 *
 * QUY TẮC
 *  - Chỉ xử lý được báo cáo đang CHỜ. Báo cáo đã xử lý rồi thì 409 REPORT_ALREADY_HANDLED (kể cả khi bấm lại cùng quyết định), để hai admin cùng bấm không
 *    ghi đè nhau: câu UPDATE có điều kiện status = 'PENDING' chỉ cho đúng một người thắng.
 *  - Mỗi lần xử lý ghi một dòng nhật ký (RESOLVE_REPORT hoặc IGNORE_REPORT) cùng giao dịch; xác nhận kèm khóa ghi thêm dòng BAN_USER.
 *  - Xác nhận kèm khóa mà người bị báo cáo là admin thì 409 CANNOT_BAN_ADMIN và TOÀN BỘ bị hủy (báo cáo vẫn chờ xử lý), không có chuyện "đã xác nhận mà chưa khóa".
 */
@Service
public class AdminReportService {

    private static final Set<String> STATUSES = Set.of("PENDING", "RESOLVED", "IGNORED");
    private static final Set<String> REASONS = Set.of("INSULT", "HARASSMENT", "SPAM", "OTHER");
    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;
    /** Số tin tối đa trong đoạn chat của chi tiết báo cáo. */
    static final int TRANSCRIPT_LIMIT = 200;
    private static final int RELATED_LIMIT = 20;

    /** Số báo cáo lỗi tối đa chấm lại trong một lần bấm "chấm lại tất cả". */
    static final int RETRIAGE_BATCH = 200;

    private static final Logger log = LoggerFactory.getLogger(AdminReportService.class);

    private final AdminReportRepository repository;
    private final AdminAuditService audit;
    private final AdminUserService adminUsers;
    private final OutboxService outbox;
    private final MlSettings ml;
    private final AmqpAdmin rabbitAdmin;

    public AdminReportService(AdminReportRepository repository, AdminAuditService audit, AdminUserService adminUsers,
                              OutboxService outbox, MlSettings ml, AmqpAdmin rabbitAdmin) {
        this.repository = repository;
        this.audit = audit;
        this.adminUsers = adminUsers;
        this.outbox = outbox;
        this.ml = ml;
        this.rabbitAdmin = rabbitAdmin;
    }

    /** Một trang báo cáo; {@code page} bắt đầu từ 0. Lấy {@code limit + 1} dòng để biết còn trang sau không. */
    @Transactional(readOnly = true)
    public AdminReportPageResponse list(String status, String reason, Integer page, Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        int pageNo = page == null ? 0 : page;
        if (size < 1 || size > MAX_LIMIT) {
            throw invalid("limit từ 1 đến " + MAX_LIMIT);
        }
        if (pageNo < 0) {
            throw invalid("page không âm");
        }
        if (status != null && !STATUSES.contains(status)) {
            throw invalid("status phải là PENDING, RESOLVED hoặc IGNORED");
        }
        if (reason != null && !REASONS.contains(reason)) {
            throw invalid("reason phải là INSULT, HARASSMENT, SPAM hoặc OTHER");
        }
        List<AdminReportSummaryResponse> rows = repository.list(status, reason, size + 1, pageNo * size);
        boolean hasMore = rows.size() > size;
        return new AdminReportPageResponse(hasMore ? rows.subList(0, size) : rows, pageNo, hasMore, repository.count(status, reason));
    }

    /**
     * Chi tiết báo cáo kèm đoạn chat. Đoạn chat là cuộc trò chuyện bị báo cáo, hoặc (với báo cáo buổi ghép cặp) cuộc trò chuyện giữa hai người của buổi đó nếu có;
     * chỉ lấy tin gửi đến lúc có báo cáo.
     */
    @Transactional(readOnly = true)
    public AdminReportDetailResponse detail(long id) {
        AdminReportSummaryResponse report = repository.find(id).orElseThrow(AdminReportService::notFound);
        long reporterId = report.reporter().id();
        long reportedId = report.reported().id();

        AdminReportDetailResponse.Session session = null;
        Long conversationId;
        if ("SESSION".equals(report.targetType())) {
            var row = repository.sessionOf(UUID.fromString(report.targetId()));
            session = row.map(AdminReportRepository.SessionRow::session).orElse(null);
            conversationId = row.flatMap(r -> repository.conversationOf(r.pairKey())).orElse(null);
        } else {
            conversationId = Long.valueOf(report.targetId());
        }

        List<AdminReportDetailResponse.Message> transcript = List.of();
        boolean truncated = false;
        if (conversationId != null) {
            transcript = repository.messages(conversationId, report.createdAt(), TRANSCRIPT_LIMIT + 1, reporterId, reportedId);
            if (transcript.size() > TRANSCRIPT_LIMIT) {
                truncated = true;
                transcript = transcript.subList(transcript.size() - TRANSCRIPT_LIMIT, transcript.size());
            }
        }
        return new AdminReportDetailResponse(report, session, conversationId, transcript, truncated, repository.related(reportedId, id, RELATED_LIMIT));
    }

    /** Xác nhận vi phạm, tùy chọn khóa luôn người bị báo cáo. Xem mô tả ở đầu lớp. Trả báo cáo sau khi xử lý. */
    @Transactional
    public AdminReportSummaryResponse resolve(long adminId, long id, String reason, boolean banUser) {
        String why = AdminUserService.cleanReason(reason);
        AdminReportSummaryResponse report = repository.find(id).orElseThrow(AdminReportService::notFound);
        handle(adminId, id, "RESOLVED", AdminAuditService.RESOLVE_REPORT, why);
        if (banUser) {
            adminUsers.ban(adminId, report.reported().id(), why != null ? why : "Xử lý báo cáo #" + id);
        }
        return repository.find(id).orElseThrow(AdminReportService::notFound);
    }

    /** Bỏ qua báo cáo (không vi phạm hoặc không đủ căn cứ). Trả báo cáo sau khi xử lý. */
    @Transactional
    public AdminReportSummaryResponse ignore(long adminId, long id, String reason) {
        String why = AdminUserService.cleanReason(reason);
        repository.find(id).orElseThrow(AdminReportService::notFound);
        handle(adminId, id, "IGNORED", AdminAuditService.IGNORE_REPORT, why);
        return repository.find(id).orElseThrow(AdminReportService::notFound);
    }

    /**
     * CHẤM LẠI điểm AI của MỘT báo cáo đang FAILED (ml-service lỗi lúc chấm) hoặc NONE (gửi khi chưa bật ml-service). Xếp lại việc report.triage qua hộp thư đi
     * trong cùng giao dịch, ai_status thành PENDING; worker chấm xong sẽ ghi DONE (hoặc FAILED nếu ml-service vẫn lỗi). Ghi nhật ký RETRIAGE_REPORT.
     *
     * Lỗi: 404 không có báo cáo; 409 ML_DISABLED (ml-service đang tắt, pairup.ml.mode=off); 409 NO_TEXT_TO_SCORE (báo cáo theo buổi ghép cặp, gọi tiếng, không có chat chữ);
     * 409 AI_NOT_RETRIABLE (báo cáo đã chấm xong hoặc đang chờ chấm, kể cả khi hai admin cùng bấm). Việc cũ của báo cáo này ở hàng thư chết (nếu có) không tự mất:
     * nút chấm lại tất cả ({@link #retriageFailed}) dọn nó.
     */
    @Transactional
    public AdminReportSummaryResponse retriage(long adminId, long id) {
        AdminReportSummaryResponse report = repository.find(id).orElseThrow(AdminReportService::notFound);
        requireMlEnabled();
        if ("SESSION".equals(report.targetType())) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_TEXT_TO_SCORE", "Báo cáo theo buổi ghép cặp (gọi tiếng) không có tin chữ để chấm");
        }
        if (!repository.markTriagePending(id)) {
            throw new ApiException(HttpStatus.CONFLICT, "AI_NOT_RETRIABLE", "Chỉ chấm lại được báo cáo đang lỗi hoặc chưa được chấm");
        }
        outbox.enqueue(Queues.REPORT_TRIAGE, Map.of("reportId", id));
        audit.record(adminId, AdminAuditService.RETRIAGE_REPORT, "REPORT", String.valueOf(id), null);
        return repository.find(id).orElseThrow(AdminReportService::notFound);
    }

    /**
     * CHẤM LẠI TẤT CẢ báo cáo FAILED (tối đa {@value #RETRIAGE_BATCH} mỗi lần, cũ trước) và DỌN hàng thư chết report.triage.dlq: trạng thái trong CSDL mới là sự thật, các việc
     * cũ ở hàng thư chết đã thừa sau khi báo cáo được xếp lại. Một dòng nhật ký RETRIAGE_REPORT cho cả lần bấm. Lỗi 409 ML_DISABLED nếu ml-service đang tắt.
     * Dọn hàng thư chết lỗi (RabbitMQ không trả lời) không làm hỏng việc xếp lại: báo cáo vẫn được chấm lại, số việc đã dọn là null.
     */
    @Transactional
    public AdminRetriageResponse retriageFailed(long adminId) {
        requireMlEnabled();
        int requeued = 0;
        for (long id : repository.failedTriageIds(RETRIAGE_BATCH)) {
            if (repository.markTriagePending(id)) {
                outbox.enqueue(Queues.REPORT_TRIAGE, Map.of("reportId", id));
                requeued++;
            }
        }
        Integer purged = null;
        try {
            purged = rabbitAdmin.purgeQueue(Queues.dlq(Queues.REPORT_TRIAGE));      // bản trả số việc đã dọn (bản có noWait thì không)
        } catch (RuntimeException e) {
            log.warn("Chấm lại báo cáo lỗi: không dọn được hàng thư chết {}: {}", Queues.dlq(Queues.REPORT_TRIAGE), e.toString());
        }
        audit.record(adminId, AdminAuditService.RETRIAGE_REPORT, "REPORT", "all-failed", "Chấm lại " + requeued + " báo cáo lỗi");
        return new AdminRetriageResponse(requeued, purged);
    }

    private void requireMlEnabled() {
        if (!ml.enabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "ML_DISABLED", "Bộ chấm điểm độc hại (ml-service) đang tắt (pairup.ml.mode=off)");
        }
    }

    private void handle(long adminId, long id, String newStatus, String action, String why) {
        if (!repository.markHandled(id, newStatus, adminId)) {
            throw new ApiException(HttpStatus.CONFLICT, "REPORT_ALREADY_HANDLED", "Báo cáo này đã được xử lý rồi");
        }
        audit.record(adminId, action, "REPORT", String.valueOf(id), why);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy báo cáo");
    }
}
