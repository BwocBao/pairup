package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.support.AdminTestBase;
import com.pairup.support.Json;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Quản lý người dùng của admin: tìm kiếm, chi tiết, khóa trọn gói và mở khóa. */
class AdminUserTest extends AdminTestBase {

    private static final Duration WAIT = Duration.ofSeconds(5);

    private int auditRows(String action, long userId) {
        return jdbc.queryForObject("select count(*) from admin_action_log where action = ? and target_type = 'USER' and target_id = ?",
                Integer.class, action, String.valueOf(userId));
    }

    // ------------------------------------------------------------------ danh sách

    @Test
    @DisplayName("Danh sách: mới tạo nhất trước, kèm trạng thái, vai trò, trình độ, lần đăng nhập gần nhất")
    void listOrderAndFields() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        var r = adminGet(admin, "/users");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<Number>>at("$.items[*].id").stream().map(Number::longValue).toList())
                .containsExactly(userId(user.email()), userId(admin.email()));
        assertThat(r.<String>at("$.items[0].email")).isEqualTo(user.email());
        assertThat(r.<String>at("$.items[0].status")).isEqualTo("ACTIVE");
        assertThat(r.<String>at("$.items[0].role")).isEqualTo("USER");
        assertThat(r.<String>at("$.items[0].level")).isEqualTo("B1");
        assertThat(r.<Boolean>at("$.items[0].emailVerified")).isTrue();
        assertThat(r.<String>at("$.items[0].lastLoginAt")).as("xác nhận email đã đăng nhập một lần").isNotBlank();
        assertThat(r.<String>at("$.items[1].role")).isEqualTo("ADMIN");
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Tìm theo một phần email, theo tên, theo đúng mã; không phân biệt hoa thường")
    void searchByEmailNameAndId() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        jdbc.update("update users set display_name = 'Nguyen Van Hoa' where email = ?", a.email());

        assertThat(adminGet(admin, "/users?q=" + a.email().substring(0, 12)).<List<String>>at("$.items[*].email")).containsExactly(a.email());
        assertThat(adminGet(admin, "/users?q=nguyen%20VAN").<List<String>>at("$.items[*].email")).containsExactly(a.email());
        // Từ khóa là số thì khớp đúng mã người dùng HOẶC một phần email có chữ số đó, nên chỉ yêu cầu có b (không yêu cầu duy nhất).
        assertThat(adminGet(admin, "/users?q=" + userId(b.email())).<List<String>>at("$.items[*].email")).contains(b.email());
        assertThat(adminGet(admin, "/users?q=khong-ai-ten-vay").<List<Object>>at("$.items")).isEmpty();
    }

    @Test
    @DisplayName("Ký tự đặc biệt của LIKE (% và _) trong từ khóa chỉ khớp đúng chữ đó, không thành ký tự đại diện")
    void likeWildcardsAreEscaped() {
        var admin = newAdmin();
        newVerifiedAccount();

        assertThat(adminGet(admin, "/users?q=%25").<List<Object>>at("$.items")).as("q=%").isEmpty();
        assertThat(adminGet(admin, "/users?q=_").<List<Object>>at("$.items")).as("q=_").isEmpty();
    }

    @Test
    @DisplayName("Lọc theo trạng thái và vai trò")
    void filters() {
        var admin = newAdmin();
        var banned = newVerifiedAccount();
        var normal = newVerifiedAccount();
        jdbc.update("update users set status = 'BANNED' where email = ?", banned.email());

        assertThat(adminGet(admin, "/users?status=BANNED").<List<String>>at("$.items[*].email")).containsExactly(banned.email());
        assertThat(adminGet(admin, "/users?status=ACTIVE").<List<String>>at("$.items[*].email")).containsExactly(normal.email(), admin.email());
        assertThat(adminGet(admin, "/users?role=ADMIN").<List<String>>at("$.items[*].email")).containsExactly(admin.email());
        assertThat(adminGet(admin, "/users?role=USER&status=ACTIVE").<List<String>>at("$.items[*].email")).containsExactly(normal.email());
    }

    @Test
    @DisplayName("Phân trang bằng before = mã người cuối trang trước: đủ người, không trùng, hasMore đúng")
    void pagination() {
        var admin = newAdmin();
        for (int i = 0; i < 4; i++) {
            newVerifiedAccount();
        }                                   // tổng 5 người (kể cả admin)

        var page1 = adminGet(admin, "/users?limit=2");
        assertThat(page1.<List<Object>>at("$.items")).hasSize(2);
        assertThat(page1.<Boolean>at("$.hasMore")).isTrue();
        long last1 = page1.<Number>at("$.items[1].id").longValue();

        var page2 = adminGet(admin, "/users?limit=2&before=" + last1);
        assertThat(page2.<Boolean>at("$.hasMore")).isTrue();
        long last2 = page2.<Number>at("$.items[1].id").longValue();

        var page3 = adminGet(admin, "/users?limit=2&before=" + last2);
        assertThat(page3.<List<Object>>at("$.items")).hasSize(1);
        assertThat(page3.<Boolean>at("$.hasMore")).isFalse();
        assertThat(page3.<Number>at("$.items[0].id").longValue()).isLessThan(last2);
    }

    @Test
    @DisplayName("Tham số sai thì 400 VALIDATION_ERROR: limit ngoài 1 đến 100, status hoặc role lạ, before không phải số")
    void validation() {
        var admin = newAdmin();

        for (String bad : new String[] {"?limit=0", "?limit=101", "?status=DELETED", "?role=BOSS", "?before=abc"}) {
            var r = adminGet(admin, "/users" + bad);
            assertThat(r.status()).as(bad).isEqualTo(400);
        }
        assertThat(adminGet(admin, "/users?limit=0").code()).isEqualTo("VALIDATION_ERROR");
        assertThat(adminGet(admin, "/users?limit=100").status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ chi tiết

    @Test
    @DisplayName("Chi tiết: hồ sơ, số liệu (báo cáo nhận về và số người khác nhau đã báo), thiết bị kèm User-Agent và IP")
    void detail() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        var reporter1 = newVerifiedAccount();
        var reporter2 = newVerifiedAccount();
        long targetId = userId(target.email());
        for (var reporter : List.of(reporter1, reporter2)) {
            long conv = openConv(reporter, target);
            assertThat(api.post("/api/reports", Json.of("conversationId", conv, "reason", "SPAM"), reporter.accessToken()).status()).isEqualTo(201);
        }
        makeFriends(target, newVerifiedAccount());
        api.send("POST", "/api/auth/login", Json.of("email", target.email(), "password", target.password(), "deviceName", "Pixel 9"), null,
                Map.of("User-Agent", "okhttp/4.12.0"));

        var r = adminGet(admin, "/users/" + targetId);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.user.email")).isEqualTo(target.email());
        assertThat(r.<List<String>>at("$.goals")).containsExactly("TRAVEL");
        assertThat(r.<Integer>at("$.dailyGoalMinutes")).isEqualTo(10);
        assertThat(r.<Integer>at("$.stats.reportsReceived")).isEqualTo(2);
        assertThat(r.<Integer>at("$.stats.distinctReporters")).isEqualTo(2);
        assertThat(r.<Integer>at("$.stats.reportsSent")).isZero();
        assertThat(r.<Integer>at("$.stats.friends")).isEqualTo(1);
        assertThat(r.<List<Object>>at("$.devices")).hasSize(2);
        assertThat(r.<String>at("$.devices[0].deviceName")).isEqualTo("Pixel 9");
        assertThat(r.<String>at("$.devices[0].deviceInfo")).isEqualTo("okhttp/4.12.0");
        assertThat(r.<String>at("$.devices[0].ip")).isNotBlank();
        assertThat(r.<Boolean>at("$.devices[0].active")).isTrue();
        assertThat(r.<Object>at("$.ban")).isNull();
    }

    @Test
    @DisplayName("Thiết bị đã đăng xuất hiện active = false; mỗi thiết bị một dòng dù đã làm mới token nhiều lần")
    void deviceActivity() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        var second = login(target, "May hai");
        refresh(second.refreshToken());
        assertThat(api.post("/api/auth/logout", null, target.accessToken()).status()).isEqualTo(204);

        var r = adminGet(admin, "/users/" + userId(target.email()));

        assertThat(r.<List<Object>>at("$.devices")).hasSize(2);
        assertThat(r.<List<Boolean>>at("$.devices[*].active")).containsExactlyInAnyOrder(true, false);
    }

    @Test
    @DisplayName("Chi tiết người dùng không tồn tại: 404 NOT_FOUND")
    void detailNotFound() {
        var admin = newAdmin();

        var r = adminGet(admin, "/users/999999");

        assertThat(r.status()).isEqualTo(404);
        assertThat(r.code()).isEqualTo("NOT_FOUND");
    }

    // ------------------------------------------------------------------ khóa

    @Test
    @DisplayName("Khóa: trạng thái BANNED, đăng nhập và làm mới token bị từ chối, access token đang cầm bị chặn ngay")
    void banBlocksAccess() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        assertThat(me(target.accessToken()).status()).isEqualTo(200);

        var r = adminPost(admin, "/users/" + userId(target.email()) + "/ban", Json.of("reason", "Quấy rối"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.user.status")).isEqualTo("BANNED");
        assertThat(me(target.accessToken()).status()).as("access token bị chặn ngay, không chờ 15 phút").isEqualTo(401);
        assertThat(refresh(target.refreshToken()).status()).isIn(401, 403);
        var login = loginRaw(target.email(), target.password(), "May");
        assertThat(login.status()).isEqualTo(403);
        assertThat(login.code()).isEqualTo("ACCOUNT_BANNED");
    }

    @Test
    @DisplayName("Khóa ghi thông tin khóa (ai, lý do, lúc nào) vào chi tiết, và đúng một dòng nhật ký có lý do, IP; khóa lặp lại không ghi thêm")
    void banIsAuditedOnce() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        long id = userId(target.email());

        var first = adminPost(admin, "/users/" + id + "/ban", Json.of("reason", "  Spam liên tục  "));
        var again = adminPost(admin, "/users/" + id + "/ban", Json.of("reason", "Lần hai"));

        assertThat(first.status()).isEqualTo(200);
        assertThat(again.status()).as("khóa lặp lại vô hại").isEqualTo(200);
        assertThat(first.<Number>at("$.ban.adminId").longValue()).isEqualTo(userId(admin.email()));
        assertThat(first.<String>at("$.ban.reason")).isEqualTo("Spam liên tục");
        assertThat(first.<String>at("$.ban.bannedAt")).isNotBlank();
        assertThat(auditRows("BAN_USER", id)).isEqualTo(1);
        var row = jdbc.queryForMap("select admin_id, detail ->> 'reason' as reason, ip from admin_action_log where action = 'BAN_USER'");
        assertThat(((Number) row.get("admin_id")).longValue()).isEqualTo(userId(admin.email()));
        assertThat(row.get("reason")).isEqualTo("Spam liên tục");
        assertThat((String) row.get("ip")).isNotBlank();
    }

    @Test
    @DisplayName("Khóa không cần body và không cần lý do: cột detail để trống")
    void banWithoutReason() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        long id = userId(target.email());

        assertThat(adminPost(admin, "/users/" + id + "/ban", null).status()).isEqualTo(200);

        assertThat(jdbc.queryForObject("select detail is null from admin_action_log where action = 'BAN_USER'", Boolean.class)).isTrue();
        assertThat(adminGet(admin, "/users/" + id).<Object>at("$.ban.reason")).isNull();
    }

    @Test
    @DisplayName("Không khóa được tài khoản admin (kể cả chính mình): 409 CANNOT_BAN_ADMIN, không đổi gì")
    void cannotBanAdmin() {
        var admin = newAdmin();
        var other = newAdmin();

        var self = adminPost(admin, "/users/" + userId(admin.email()) + "/ban", null);
        var peer = adminPost(admin, "/users/" + userId(other.email()) + "/ban", null);

        assertThat(self.status()).isEqualTo(409);
        assertThat(self.code()).isEqualTo("CANNOT_BAN_ADMIN");
        assertThat(peer.code()).isEqualTo("CANNOT_BAN_ADMIN");
        assertThat(jdbc.queryForObject("select count(*) from users where status = 'BANNED'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Khóa người không tồn tại: 404; lý do quá 500 ký tự: 400 và chưa khóa")
    void banValidation() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        long id = userId(target.email());

        assertThat(adminPost(admin, "/users/999999/ban", null).status()).isEqualTo(404);
        var tooLong = adminPost(admin, "/users/" + id + "/ban", Json.of("reason", "x".repeat(501)));
        assertThat(tooLong.status()).isEqualTo(400);
        assertThat(tooLong.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, id)).isEqualTo("ACTIVE");
        assertThat(adminPost(admin, "/users/" + id + "/ban", Json.of("reason", "x".repeat(500))).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Người dùng thường không khóa được ai (403) và không có gì thay đổi")
    void regularUserCannotBan() {
        var user = newVerifiedAccount();
        var victim = newVerifiedAccount();

        var r = api.post("/api/admin/users/" + userId(victim.email()) + "/ban", null, user.accessToken());

        assertThat(r.status()).isEqualTo(403);
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, userId(victim.email()))).isEqualTo("ACTIVE");
    }

    // ------------------------------------------------------------------ hiệu lực trọn gói của việc khóa

    @Test
    @DisplayName("Khóa đóng mọi kết nối WebSocket đang mở của người đó")
    void banClosesWebSockets() throws Exception {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        wsConnect(target.accessToken());
        long id = userId(target.email());
        await().atMost(WAIT).until(() -> wsRegistry.countOf(id) == 1);

        adminPost(admin, "/users/" + id + "/ban", null);

        await().atMost(WAIT).until(() -> wsRegistry.countOf(id) == 0);
    }

    @Test
    @DisplayName("Khóa rút người đó khỏi hàng đợi ghép cặp")
    void banRemovesFromMatchQueue() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        long id = userId(target.email());
        assertThat(api.post("/api/match/join", null, target.accessToken()).<String>at("$.status")).isEqualTo("WAITING");
        assertThat(jdbc.queryForObject("select count(*) from match_queue where user_id = ?", Integer.class, id)).isEqualTo(1);

        adminPost(admin, "/users/" + id + "/ban", null);

        assertThat(jdbc.queryForObject("select count(*) from match_queue where user_id = ?", Integer.class, id)).isZero();
        // và ghi nhật ký hàng đợi với kết cục BANNED (không tính vào tỉ lệ hủy tìm)
        assertThat(jdbc.queryForList("select outcome from match_queue_log where user_id = ?", String.class, id)).containsExactly("BANNED");
    }

    @Test
    @DisplayName("Khóa kết thúc buổi ghép cặp đang diễn ra với lý do BANNED, người kia vẫn được ghi phút đã nói")
    void banEndsActiveMatchSession() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        var peer = newVerifiedAccount();
        long id = userId(target.email());
        openConv(target, peer);
        UUID session = matchSession(target, peer, "ACTIVE", null, null, null, ago(1), 0, "TRAVEL");

        adminPost(admin, "/users/" + id + "/ban", null);

        var row = jdbc.queryForMap("select status, end_reason, ended_at is not null as ended from match_session where id = ?", session);
        assertThat(row.get("status")).isEqualTo("ENDED");
        assertThat(row.get("end_reason")).isEqualTo("BANNED");
        assertThat(row.get("ended")).isEqualTo(true);
        assertThat(api.get("/api/match/current", peer.accessToken()).<String>at("$.status")).as("người kia rảnh lại").isEqualTo("IDLE");
    }

    @Test
    @DisplayName("Khóa hủy cuộc gọi bạn bè đang đổ chuông (CANCELLED, không ghi cuộc gọi lỡ) và kết thúc cuộc đang gọi (ENDED)")
    void banEndsFriendCalls() {
        var admin = newAdmin();
        var caller = newVerifiedAccount();
        var callee = newVerifiedAccount();
        var talker = newVerifiedAccount();
        var other = newVerifiedAccount();
        long ring = makeFriends(caller, callee);
        long talk = makeFriends(talker, other);
        String ringing = api.post("/api/conversations/" + ring + "/call", null, caller.accessToken()).at("$.callId");
        String accepted = api.post("/api/conversations/" + talk + "/call", null, talker.accessToken()).at("$.callId");
        assertThat(api.post("/api/calls/" + accepted + "/accept", null, other.accessToken()).status()).isEqualTo(200);

        adminPost(admin, "/users/" + userId(caller.email()) + "/ban", null);
        adminPost(admin, "/users/" + userId(talker.email()) + "/ban", null);

        assertThat(jdbc.queryForObject("select status from direct_call where id = ?", String.class, UUID.fromString(ringing))).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from direct_call where id = ?", String.class, UUID.fromString(accepted))).isEqualTo("ENDED");
        assertThat(jdbc.queryForObject("select count(*) from notification where type = 'MISSED_CALL'", Integer.class)).as("bị khóa không để lại cuộc gọi lỡ").isZero();
    }

    // ------------------------------------------------------------------ mở khóa

    @Test
    @DisplayName("Mở khóa: về ACTIVE, đăng nhập lại được, thông tin khóa biến mất, ghi nhật ký UNBAN_USER; mở khóa lặp lại không ghi thêm")
    void unban() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        long id = userId(target.email());
        adminPost(admin, "/users/" + id + "/ban", null);
        assertThat(loginRaw(target.email(), target.password(), "May").status()).isEqualTo(403);

        var r = adminPost(admin, "/users/" + id + "/unban", Json.of("reason", "Khiếu nại đúng"));
        var again = adminPost(admin, "/users/" + id + "/unban", null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.user.status")).isEqualTo("ACTIVE");
        assertThat(r.<Object>at("$.ban")).isNull();
        assertThat(again.status()).isEqualTo(200);
        assertThat(loginRaw(target.email(), target.password(), "May").status()).isEqualTo(200);
        assertThat(auditRows("UNBAN_USER", id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'UNBAN_USER'", String.class)).isEqualTo("Khiếu nại đúng");
    }

    @Test
    @DisplayName("Mở khóa không làm sống lại các phiên đã bị thu hồi lúc khóa: token cũ vẫn vô dụng")
    void unbanDoesNotRestoreOldSessions() {
        var admin = newAdmin();
        var target = newVerifiedAccount();
        long id = userId(target.email());
        adminPost(admin, "/users/" + id + "/ban", null);

        adminPost(admin, "/users/" + id + "/unban", null);

        assertThat(me(target.accessToken()).status()).isEqualTo(401);
        assertThat(refresh(target.refreshToken()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Mở khóa người không tồn tại: 404")
    void unbanNotFound() {
        var admin = newAdmin();

        assertThat(adminPost(admin, "/users/999999/unban", null).status()).isEqualTo(404);
    }
}
