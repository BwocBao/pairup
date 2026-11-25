package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.AdminTestBase;
import com.pairup.support.Api;
import com.pairup.support.Json;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Xử lý báo cáo của admin: danh sách ưu tiên, chi tiết kèm đoạn chat, xác nhận (có thể khóa luôn), bỏ qua, và an toàn khi hai admin cùng bấm. */
class AdminReportTest extends AdminTestBase {

    /** Người dùng {@code reporter} báo cáo {@code reported} qua cuộc trò chuyện của hai người (đường thật của app). Trả mã báo cáo. */
    private long report(Account reporter, Account reported, String reason) {
        long conv = openConv(reporter, reported);
        var r = api.post("/api/reports", Json.of("conversationId", conv, "reason", reason), reporter.accessToken());
        assertThat(r.status()).as("tạo báo cáo").isEqualTo(201);
        return r.<Number>at("$.id").longValue();
    }

    private void setCreated(long reportId, Instant at) {
        jdbc.update("update report set created_at = ? where id = ?", Timestamp.from(at), reportId);
    }

    private void setAiScore(long reportId, double score) {
        jdbc.update("update report set ai_status = 'DONE', ai_label = 'TOXIC', ai_score = ?, ai_reason = 'Có lời lẽ thô tục' where id = ?", score, reportId);
    }

    private void message(long conversationId, Account sender, String content, Instant at) {
        jdbc.update("insert into direct_message (conversation_id, sender_id, content, client_msg_id, created_at) values (?, ?, ?, ?, ?)",
                conversationId, userId(sender.email()), content, UUID.randomUUID().toString(), Timestamp.from(at));
    }

    private int auditRows(String action, long reportOrUserId, String targetType) {
        return jdbc.queryForObject("select count(*) from admin_action_log where action = ? and target_type = ? and target_id = ?", Integer.class,
                action, targetType, String.valueOf(reportOrUserId));
    }

    private List<Long> ids(Api.Resp r) {
        return r.<List<Number>>at("$.items[*].id").stream().map(Number::longValue).toList();
    }

    // ------------------------------------------------------------------ danh sách

    @Test
    @DisplayName("Danh sách ưu tiên: chờ xử lý trước; nhiều người KHÁC NHAU báo cáo trước, rồi điểm AI cao (chưa có điểm xếp sau), rồi cũ trước; đã xử lý xếp cuối")
    void priorityOrder() {
        var admin = newAdmin();
        var u1 = newVerifiedAccount();
        var u2 = newVerifiedAccount();
        var u3 = newVerifiedAccount();
        var u4 = newVerifiedAccount();
        var x = newVerifiedAccount();
        var y = newVerifiedAccount();
        var z = newVerifiedAccount();
        var w = newVerifiedAccount();
        var v = newVerifiedAccount();
        long r1 = report(u1, x, "SPAM");            // x: 2 người khác nhau
        long r2 = report(u2, x, "SPAM");
        long r3 = report(u3, y, "INSULT");          // y: 1 người, điểm AI 0.9
        long r4 = report(u1, z, "OTHER");           // z: 1 người, chưa có điểm
        long r5 = report(u2, w, "HARASSMENT");      // w: 1 người, điểm AI 0.3
        long r6 = report(u4, v, "SPAM");            // sẽ được xử lý
        setCreated(r1, ago(10));
        setCreated(r2, ago(9));
        setAiScore(r3, 0.9);
        setAiScore(r5, 0.3);
        assertThat(adminPost(admin, "/reports/" + r6 + "/ignore", null).status()).isEqualTo(200);

        var r = adminGet(admin, "/reports");

        assertThat(ids(r)).containsExactly(r1, r2, r3, r5, r4, r6);
        assertThat(r.<Number>at("$.total").longValue()).isEqualTo(6);
        assertThat(r.<Integer>at("$.items[0].distinctReporters")).isEqualTo(2);
        assertThat(r.<Integer>at("$.items[2].distinctReporters")).isEqualTo(1);
    }

    @Test
    @DisplayName("Một người báo cáo cùng một người qua nhiều nơi (cuộc trò chuyện và buổi ghép cặp) chỉ tính MỘT người báo cáo")
    void sameReporterCountsOnce() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long byChat = report(reporter, reported, "SPAM");
        UUID session = matchSession(reporter, reported, "ENDED", "NEXT", null, null, ago(2), 300, "TRAVEL");
        assertThat(api.post("/api/reports", Json.of("sessionId", session.toString(), "reason", "INSULT"), reporter.accessToken()).status()).isEqualTo(201);

        var r = adminGet(admin, "/reports");

        assertThat(r.<List<Object>>at("$.items")).hasSize(2);
        assertThat(r.<List<Integer>>at("$.items[*].distinctReporters")).containsExactly(1, 1);
        assertThat(ids(r)).contains(byChat);
    }

    @Test
    @DisplayName("Mỗi dòng đủ thông tin: lý do, mô tả, đích, người báo cáo, người bị báo cáo, trạng thái AI (hiện NONE) và chưa có người xử lý")
    void summaryFields() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        long id = api.post("/api/reports", Json.of("conversationId", conv, "reason", "HARASSMENT", "description", "Nhắn tin liên tục"), reporter.accessToken())
                .<Number>at("$.id").longValue();

        var r = adminGet(admin, "/reports");

        assertThat(r.<Number>at("$.items[0].id").longValue()).isEqualTo(id);
        assertThat(r.<String>at("$.items[0].status")).isEqualTo("PENDING");
        assertThat(r.<String>at("$.items[0].reason")).isEqualTo("HARASSMENT");
        assertThat(r.<String>at("$.items[0].description")).isEqualTo("Nhắn tin liên tục");
        assertThat(r.<String>at("$.items[0].targetType")).isEqualTo("CONVERSATION");
        assertThat(r.<String>at("$.items[0].targetId")).isEqualTo(String.valueOf(conv));
        assertThat(r.<String>at("$.items[0].reporter.email")).isEqualTo(reporter.email());
        assertThat(r.<String>at("$.items[0].reported.email")).isEqualTo(reported.email());
        assertThat(r.<String>at("$.items[0].reported.status")).isEqualTo("ACTIVE");
        assertThat(r.<String>at("$.items[0].aiStatus")).isEqualTo("NONE");
        assertThat(r.<Object>at("$.items[0].aiScore")).isNull();
        assertThat(r.<Object>at("$.items[0].handledById")).isNull();
        assertThat(r.<Object>at("$.items[0].handledAt")).isNull();
    }

    @Test
    @DisplayName("Lọc theo trạng thái và lý do; tổng số và phân trang (page từ 0, hasMore đúng, không trùng giữa các trang)")
    void filtersAndPagination() {
        var admin = newAdmin();
        var reported = newVerifiedAccount();
        List<Long> all = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            all.add(report(newVerifiedAccount(), reported, i < 2 ? "INSULT" : "SPAM"));
        }
        assertThat(adminPost(admin, "/reports/" + all.get(0) + "/resolve", null).status()).isEqualTo(200);

        assertThat(adminGet(admin, "/reports?status=RESOLVED").<Number>at("$.total").longValue()).isEqualTo(1);
        assertThat(adminGet(admin, "/reports?status=PENDING").<Number>at("$.total").longValue()).isEqualTo(4);
        assertThat(ids(adminGet(admin, "/reports?reason=INSULT"))).containsExactlyInAnyOrder(all.get(0), all.get(1));
        assertThat(ids(adminGet(admin, "/reports?status=PENDING&reason=INSULT"))).containsExactly(all.get(1));

        var p0 = adminGet(admin, "/reports?limit=2&page=0");
        var p1 = adminGet(admin, "/reports?limit=2&page=1");
        var p2 = adminGet(admin, "/reports?limit=2&page=2");
        assertThat(p0.<Boolean>at("$.hasMore")).isTrue();
        assertThat(p1.<Boolean>at("$.hasMore")).isTrue();
        assertThat(p2.<Boolean>at("$.hasMore")).isFalse();
        List<Long> seen = new ArrayList<>(ids(p0));
        seen.addAll(ids(p1));
        seen.addAll(ids(p2));
        assertThat(seen).hasSize(5).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(all);
        assertThat(p2.<Number>at("$.total").longValue()).isEqualTo(5);
    }

    @Test
    @DisplayName("Tham số sai thì 400 VALIDATION_ERROR")
    void validation() {
        var admin = newAdmin();

        for (String bad : new String[] {"?limit=0", "?limit=101", "?page=-1", "?status=DONE", "?reason=RUDE", "?page=abc"}) {
            assertThat(adminGet(admin, "/reports" + bad).status()).as(bad).isEqualTo(400);
        }
        assertThat(adminGet(admin, "/reports?limit=0").code()).isEqualTo("VALIDATION_ERROR");
        assertThat(adminGet(admin, "/reports").<List<Object>>at("$.items")).isEmpty();
    }

    // ------------------------------------------------------------------ chi tiết

    @Test
    @DisplayName("Chi tiết báo cáo cuộc trò chuyện: đoạn chat cũ đến mới kèm vai trò, KHÔNG có tin gửi sau lúc báo cáo; có các báo cáo khác của cùng người")
    void detailOfConversationReport() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var other = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        message(conv, reported, "tin thứ nhất", ago(3));
        message(conv, reporter, "đừng nhắn nữa", ago(2));
        long id = report(reporter, reported, "HARASSMENT");
        setCreated(id, ago(1));
        message(conv, reported, "tin sau khi báo cáo", Instant.now());
        long otherReport = report(other, reported, "SPAM");

        var r = adminGet(admin, "/reports/" + id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.report.id").longValue()).isEqualTo(id);
        assertThat(r.<Number>at("$.conversationId").longValue()).isEqualTo(conv);
        assertThat(r.<List<String>>at("$.transcript[*].content")).containsExactly("tin thứ nhất", "đừng nhắn nữa");
        assertThat(r.<List<String>>at("$.transcript[*].role")).containsExactly("REPORTED", "REPORTER");
        assertThat(r.<Number>at("$.transcript[0].senderId").longValue()).isEqualTo(userId(reported.email()));
        assertThat(r.<Boolean>at("$.transcriptTruncated")).isFalse();
        assertThat(r.<Object>at("$.session")).isNull();
        assertThat(r.<List<Number>>at("$.related[*].id").stream().map(Number::longValue).toList()).containsExactly(otherReport);
    }

    @Test
    @DisplayName("Chi tiết báo cáo buổi ghép cặp: thông tin buổi (chủ đề, lý do kết thúc, thời lượng) và đoạn chat giữa hai người nếu có")
    void detailOfSessionReport() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        UUID session = matchSession(a, b, "ENDED", "NEXT", null, null, ago(2), 600, "TRAVEL");
        long conv = openConv(a, b);
        message(conv, b, "hello", ago(1).minusSeconds(60));
        long id = api.post("/api/reports", Json.of("sessionId", session.toString(), "reason", "INSULT"), a.accessToken()).<Number>at("$.id").longValue();

        var r = adminGet(admin, "/reports/" + id);

        assertThat(r.<String>at("$.report.targetType")).isEqualTo("SESSION");
        assertThat(r.<String>at("$.session.matchSessionId")).isEqualTo(session.toString());
        assertThat(r.<String>at("$.session.topic")).isEqualTo("TRAVEL");
        assertThat(r.<String>at("$.session.endReason")).isEqualTo("NEXT");
        assertThat(r.<Integer>at("$.session.durationSeconds")).isEqualTo(600);
        assertThat(r.<Number>at("$.conversationId").longValue()).isEqualTo(conv);
        assertThat(r.<List<String>>at("$.transcript[*].content")).containsExactly("hello");
    }

    @Test
    @DisplayName("Báo cáo buổi ghép cặp mà hai người chưa nhắn tin: không có cuộc trò chuyện, đoạn chat rỗng")
    void detailOfSessionReportWithoutChat() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        UUID session = matchSession(a, b, "ENDED", "NEXT", null, null, ago(2), 60, null);
        long id = api.post("/api/reports", Json.of("sessionId", session.toString(), "reason", "SPAM"), a.accessToken()).<Number>at("$.id").longValue();

        var r = adminGet(admin, "/reports/" + id);

        assertThat(r.<Object>at("$.conversationId")).isNull();
        assertThat(r.<List<Object>>at("$.transcript")).isEmpty();
        assertThat(r.<Object>at("$.session.topic")).isNull();
    }

    @Test
    @DisplayName("Đoạn chat quá 200 tin: giữ 200 tin MỚI NHẤT, vẫn cũ đến mới, và transcriptTruncated = true")
    void transcriptTruncation() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long conv = openConv(reporter, reported);
        Instant base = ago(5);
        for (int i = 1; i <= 205; i++) {
            message(conv, i % 2 == 0 ? reporter : reported, "tin " + i, base.plusSeconds(i));
        }
        long id = report(reporter, reported, "SPAM");

        var r = adminGet(admin, "/reports/" + id);

        List<String> contents = r.at("$.transcript[*].content");
        assertThat(contents).hasSize(200);
        assertThat(contents.get(0)).isEqualTo("tin 6");
        assertThat(contents.get(199)).isEqualTo("tin 205");
        assertThat(r.<Boolean>at("$.transcriptTruncated")).isTrue();
    }

    @Test
    @DisplayName("Chi tiết báo cáo không tồn tại: 404 NOT_FOUND")
    void detailNotFound() {
        var admin = newAdmin();

        var r = adminGet(admin, "/reports/999999");

        assertThat(r.status()).isEqualTo(404);
        assertThat(r.code()).isEqualTo("NOT_FOUND");
    }

    // ------------------------------------------------------------------ xác nhận vi phạm

    @Test
    @DisplayName("Xác nhận vi phạm: RESOLVED, ghi người xử lý và lúc xử lý, một dòng nhật ký RESOLVE_REPORT kèm lý do; KHÔNG tự khóa người bị báo cáo")
    void resolve() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long id = report(reporter, reported, "INSULT");

        var r = adminPost(admin, "/reports/" + id + "/resolve", Json.of("reason", "  Chat xúc phạm  "));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("RESOLVED");
        assertThat(r.<Number>at("$.handledById").longValue()).isEqualTo(userId(admin.email()));
        assertThat(r.<String>at("$.handledByName")).isNotBlank();
        assertThat(r.<String>at("$.handledAt")).isNotBlank();
        assertThat(auditRows("RESOLVE_REPORT", id, "REPORT")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'RESOLVE_REPORT'", String.class)).isEqualTo("Chat xúc phạm");
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, userId(reported.email()))).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action = 'BAN_USER'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Xác nhận kèm banUser: báo cáo RESOLVED và người bị báo cáo bị khóa trọn gói (không đăng nhập, token bị chặn), nhật ký có cả RESOLVE_REPORT và BAN_USER")
    void resolveWithBan() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long id = report(reporter, reported, "HARASSMENT");
        long reportedId = userId(reported.email());

        var r = adminPost(admin, "/reports/" + id + "/resolve", Json.of("reason", "Quấy rối", "banUser", true));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("RESOLVED");
        assertThat(r.<String>at("$.reported.status")).isEqualTo("BANNED");
        assertThat(me(reported.accessToken()).status()).isEqualTo(401);
        assertThat(loginRaw(reported.email(), reported.password(), "May").status()).isEqualTo(403);
        assertThat(auditRows("RESOLVE_REPORT", id, "REPORT")).isEqualTo(1);
        assertThat(auditRows("BAN_USER", reportedId, "USER")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'BAN_USER'", String.class)).isEqualTo("Quấy rối");
    }

    @Test
    @DisplayName("Xác nhận kèm khóa không nhập lý do: nhật ký khóa ghi sẵn \"Xử lý báo cáo #mã\" để truy ngược được")
    void resolveWithBanDefaultReason() {
        var admin = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "SPAM");

        assertThat(adminPost(admin, "/reports/" + id + "/resolve", Json.of("banUser", true)).status()).isEqualTo(200);

        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'BAN_USER'", String.class)).isEqualTo("Xử lý báo cáo #" + id);
    }

    @Test
    @DisplayName("Xác nhận kèm khóa mà người bị báo cáo là admin: 409 CANNOT_BAN_ADMIN và HỦY TOÀN BỘ (báo cáo vẫn chờ, không có dòng nhật ký nào)")
    void resolveWithBanOfAdminRollsBack() {
        var admin = newAdmin();
        var target = newAdmin();
        var reporter = newVerifiedAccount();
        long id = report(reporter, target, "OTHER");

        var r = adminPost(admin, "/reports/" + id + "/resolve", Json.of("banUser", true));

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("CANNOT_BAN_ADMIN");
        assertThat(jdbc.queryForObject("select status from report where id = ?", String.class, id)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log", Integer.class)).isZero();
        assertThat(adminPost(admin, "/reports/" + id + "/resolve", null).status()).as("không kèm khóa thì xác nhận được").isEqualTo(200);
    }

    // ------------------------------------------------------------------ bỏ qua

    @Test
    @DisplayName("Bỏ qua: IGNORED, ghi người xử lý, nhật ký IGNORE_REPORT kèm lý do, người bị báo cáo không bị gì")
    void ignore() {
        var admin = newAdmin();
        var reported = newVerifiedAccount();
        long id = report(newVerifiedAccount(), reported, "OTHER");

        var r = adminPost(admin, "/reports/" + id + "/ignore", Json.of("reason", "Không đủ căn cứ"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("IGNORED");
        assertThat(r.<Number>at("$.handledById").longValue()).isEqualTo(userId(admin.email()));
        assertThat(auditRows("IGNORE_REPORT", id, "REPORT")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'IGNORE_REPORT'", String.class)).isEqualTo("Không đủ căn cứ");
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, userId(reported.email()))).isEqualTo("ACTIVE");
    }

    // ------------------------------------------------------------------ xử lý lặp lại, đồng thời, đầu vào sai

    @Test
    @DisplayName("Báo cáo đã xử lý thì xử lý lại bị 409 REPORT_ALREADY_HANDLED (cả cùng quyết định lẫn quyết định ngược), trạng thái và nhật ký không đổi")
    void alreadyHandled() {
        var admin = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "SPAM");
        assertThat(adminPost(admin, "/reports/" + id + "/resolve", null).status()).isEqualTo(200);

        var again = adminPost(admin, "/reports/" + id + "/resolve", null);
        var opposite = adminPost(admin, "/reports/" + id + "/ignore", null);

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("REPORT_ALREADY_HANDLED");
        assertThat(opposite.code()).isEqualTo("REPORT_ALREADY_HANDLED");
        assertThat(jdbc.queryForObject("select status from report where id = ?", String.class, id)).isEqualTo("RESOLVED");
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Xác nhận lặp lại kèm banUser trên báo cáo đã xử lý: 409 và KHÔNG khóa ai")
    void alreadyHandledDoesNotBan() {
        var admin = newAdmin();
        var reported = newVerifiedAccount();
        long id = report(newVerifiedAccount(), reported, "SPAM");
        adminPost(admin, "/reports/" + id + "/ignore", null);

        var r = adminPost(admin, "/reports/" + id + "/resolve", Json.of("banUser", true));

        assertThat(r.status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, userId(reported.email()))).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("Hai admin cùng xác nhận một báo cáo cùng lúc: đúng MỘT người thắng (200), người kia 409, chỉ một dòng nhật ký")
    void concurrentHandling() throws Exception {
        var first = newAdmin();
        var second = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "INSULT");

        var a = CompletableFuture.supplyAsync(() -> adminPost(first, "/reports/" + id + "/resolve", null).status());
        var b = CompletableFuture.supplyAsync(() -> adminPost(second, "/reports/" + id + "/ignore", null).status());

        assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where target_type = 'REPORT'", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("ml-service đang tắt (mặc định, pairup.ml.mode=off): chấm lại một báo cáo hoặc tất cả đều 409 ML_DISABLED và không đổi gì")
    void retriageWhenMlIsDisabled() {
        var admin = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "SPAM");
        jdbc.update("update report set ai_status = 'FAILED' where id = ?", id);

        var one = adminPost(admin, "/reports/" + id + "/retriage", null);
        var all = adminPost(admin, "/reports/retriage-failed", null);

        assertThat(one.status()).isEqualTo(409);
        assertThat(one.code()).isEqualTo("ML_DISABLED");
        assertThat(all.status()).isEqualTo(409);
        assertThat(all.code()).isEqualTo("ML_DISABLED");
        assertThat(jdbc.queryForObject("select ai_status from report where id = ?", String.class, id)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action = 'RETRIAGE_REPORT'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Xử lý báo cáo không tồn tại: 404; lý do quá 500 ký tự: 400 và báo cáo vẫn chờ")
    void handleValidation() {
        var admin = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "SPAM");

        assertThat(adminPost(admin, "/reports/999999/resolve", null).status()).isEqualTo(404);
        assertThat(adminPost(admin, "/reports/999999/ignore", null).status()).isEqualTo(404);
        var tooLong = adminPost(admin, "/reports/" + id + "/resolve", Json.of("reason", "x".repeat(501)));
        assertThat(tooLong.status()).isEqualTo(400);
        assertThat(tooLong.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(adminPost(admin, "/reports/" + id + "/ignore", Json.of("reason", "x".repeat(501))).status()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select status from report where id = ?", String.class, id)).isEqualTo("PENDING");
    }

    // ------------------------------------------------------------------ phân quyền

    @Test
    @DisplayName("Chưa đăng nhập 401, người dùng thường 403 ở mọi API báo cáo; báo cáo không đổi")
    void authorization() {
        var user = newVerifiedAccount();
        long id = report(user, newVerifiedAccount(), "SPAM");

        for (String path : new String[] {"/api/admin/reports", "/api/admin/reports/" + id}) {
            assertThat(api.get(path).status()).as(path).isEqualTo(401);
            assertThat(api.get(path, user.accessToken()).status()).as(path).isEqualTo(403);
        }
        for (String path : new String[] {"/resolve", "/ignore"}) {
            assertThat(api.post("/api/admin/reports/" + id + path, null).status()).isEqualTo(401);
            assertThat(api.post("/api/admin/reports/" + id + path, null, user.accessToken()).status()).isEqualTo(403);
        }
        assertThat(jdbc.queryForObject("select status from report where id = ?", String.class, id)).isEqualTo("PENDING");
    }
}
