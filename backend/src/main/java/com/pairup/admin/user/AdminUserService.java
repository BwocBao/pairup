package com.pairup.admin.user;

import com.pairup.admin.audit.AdminAuditService;
import com.pairup.admin.auth.AdminAuthService;
import com.pairup.admin.user.dto.AdminBanInfoResponse;
import com.pairup.admin.user.dto.AdminUserDetailResponse;
import com.pairup.admin.user.dto.AdminUserPageResponse;
import com.pairup.admin.user.dto.AdminUserSummaryResponse;
import com.pairup.auth.service.RefreshTokenService;
import com.pairup.ai.service.AiSessionService;
import com.pairup.call.service.CallService;
import com.pairup.common.error.ApiException;
import com.pairup.match.repository.MatchSessionRepository;
import com.pairup.match.service.MatchQueueService;
import com.pairup.match.service.MatchSessionService;
import com.pairup.progress.service.GoalCalendar;
import com.pairup.progress.service.GoalService;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quản lý người dùng của trang admin: tìm kiếm, xem chi tiết, khóa và mở khóa tài khoản.
 *
 * KHÓA TÀI KHOẢN là một thao tác trọn gói trong MỘT giao dịch (một việc hỏng thì không việc nào có hiệu lực, không bao giờ có người "khóa một nửa"):
 *  1. đổi trạng thái sang BANNED (không đăng nhập hay làm mới token được nữa);
 *  2. thu hồi mọi phiên đăng nhập: refresh token trong CSDL, access token đang cầm bị chặn NGAY qua Redis, và mọi kết nối WebSocket bị đóng;
 *  3. rút khỏi hàng đợi ghép cặp;
 *  4. kết thúc buổi ghép cặp đang diễn ra (lý do BANNED, người kia nhận SESSION_ENDED);
 *  5. hủy hoặc kết thúc các cuộc gọi bạn bè đang đổ chuông hoặc đang gọi;
 *  6. đóng buổi luyện với gia sư AI đang chạy (ABANDONED), để người đó không còn bị coi là đang bận;
 *  7. ghi nhật ký thao tác của admin.
 * Không khóa được tài khoản ADMIN (kể cả chính mình). Khóa lặp lại vô hại: đã bị khóa thì không làm gì và không ghi nhật ký thêm.
 * MỞ KHÓA chỉ đổi trạng thái về ACTIVE: các phiên đã thu hồi không sống lại, người dùng phải đăng nhập lại.
 */
@Service
public class AdminUserService {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 100;
    private static final Set<String> STATUSES = Set.of("ACTIVE", "BANNED");
    private static final Set<String> ROLES = Set.of("USER", "ADMIN");
    private static final int MAX_REASON = 500;

    private final AdminUserRepository repository;
    private final UserRepository users;
    private final RefreshTokenService refreshTokens;
    private final MatchQueueService matchQueue;
    private final MatchSessionRepository matchSessions;
    private final MatchSessionService matchSessionService;
    private final CallService calls;
    private final AdminAuditService audit;
    private final GoalService goals;
    private final GoalCalendar calendar;
    private final AiSessionService aiSessions;

    public AdminUserService(AdminUserRepository repository, UserRepository users, RefreshTokenService refreshTokens, MatchQueueService matchQueue,
                            MatchSessionRepository matchSessions, MatchSessionService matchSessionService, CallService calls,
                            AdminAuditService audit, GoalService goals, GoalCalendar calendar, AiSessionService aiSessions) {
        this.repository = repository;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.matchQueue = matchQueue;
        this.matchSessions = matchSessions;
        this.matchSessionService = matchSessionService;
        this.calls = calls;
        this.audit = audit;
        this.goals = goals;
        this.calendar = calendar;
        this.aiSessions = aiSessions;
    }

    /** Một trang người dùng. Lấy {@code limit + 1} dòng để biết còn trang sau không (hasMore) mà không phải đếm. */
    @Transactional(readOnly = true)
    public AdminUserPageResponse search(String query, String status, String role, Long before, Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw invalid("limit từ 1 đến " + MAX_LIMIT);
        }
        if (status != null && !STATUSES.contains(status)) {
            throw invalid("status phải là ACTIVE hoặc BANNED");
        }
        if (role != null && !ROLES.contains(role)) {
            throw invalid("role phải là USER hoặc ADMIN");
        }
        List<AdminUserSummaryResponse> rows = repository.search(query, status, role, before, size + 1);
        boolean hasMore = rows.size() > size;
        return new AdminUserPageResponse(hasMore ? rows.subList(0, size) : rows, hasMore);
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse detail(Long userId) {
        AdminUserSummaryResponse summary = repository.findSummary(userId).orElseThrow(AdminUserService::notFound);
        User user = users.findById(userId).orElseThrow(AdminUserService::notFound);
        AdminBanInfoResponse ban = "BANNED".equals(summary.status()) ? banInfo(userId) : null;
        return new AdminUserDetailResponse(summary, List.copyOf(user.getGoals()), user.getDailyGoalMinutes(),
                goals.streakOf(user, calendar.today(), false).current(), user.getStreakBest(), user.getLevelChangedAt(),
                repository.stats(userId), repository.devices(userId), ban);
    }

    /** Khóa tài khoản, xem mô tả ở đầu lớp. {@code reason} tùy chọn, tối đa 500 ký tự, được ghi vào nhật ký. Trả chi tiết sau khi khóa. */
    @Transactional
    public AdminUserDetailResponse ban(long adminId, Long userId, String reason) {
        String why = cleanReason(reason);
        User user = users.findById(userId).orElseThrow(AdminUserService::notFound);
        if (AdminAuthService.ADMIN.equals(user.getRole())) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_BAN_ADMIN", "Không khóa được tài khoản admin");
        }
        if (users.changeStatus(userId, "BANNED") == 1) {
            refreshTokens.revokeAllOfUser(userId);
            matchQueue.leave(userId, MatchQueueService.Exit.BANNED);
            matchSessions.findActiveOf(userId).ifPresent(s -> matchSessionService.end(userId, s.getId(), MatchSessionService.BANNED));
            calls.onUserBanned(userId);
            aiSessions.onUserBanned(userId);
            audit.record(adminId, AdminAuditService.BAN_USER, "USER", String.valueOf(userId), why);
        }
        return detail(userId);
    }

    /** Mở khóa tài khoản (chỉ đổi trạng thái về ACTIVE). Đã ACTIVE thì không làm gì và không ghi nhật ký. Trả chi tiết sau khi mở khóa. */
    @Transactional
    public AdminUserDetailResponse unban(long adminId, Long userId, String reason) {
        String why = cleanReason(reason);
        users.findById(userId).orElseThrow(AdminUserService::notFound);
        if (users.changeStatus(userId, "ACTIVE") == 1) {
            audit.record(adminId, AdminAuditService.UNBAN_USER, "USER", String.valueOf(userId), why);
        }
        return detail(userId);
    }

    /** Lần khóa gần nhất của người này (ai, lúc nào, lý do) lấy từ nhật ký; null nếu bị khóa bằng cách khác (không có dòng nhật ký). */
    private AdminBanInfoResponse banInfo(Long userId) {
        return audit.latest(AdminAuditService.BAN_USER, "USER", String.valueOf(userId))
                .map(e -> new AdminBanInfoResponse(e.adminId(), e.adminName(), e.reason(), e.createdAt()))
                .orElse(null);
    }

    /** Chuẩn hóa lý do admin nhập: cắt khoảng trắng hai đầu, rỗng thành null, quá 500 ký tự thì 400. */
    public static String cleanReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.strip();
        if (trimmed.length() > MAX_REASON) {
            throw invalid("Lý do tối đa " + MAX_REASON + " ký tự");
        }
        return trimmed;
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy người dùng");
    }
}
