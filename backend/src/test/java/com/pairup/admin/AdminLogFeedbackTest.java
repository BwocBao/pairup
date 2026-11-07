package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.AdminTestBase;
import com.pairup.support.Api;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Nhật ký thao tác của admin và góp ý, báo lỗi của người dùng. */
class AdminLogFeedbackTest extends AdminTestBase {

    private List<Long> ids(Api.Resp r) {
        return r.<List<Number>>at("$.items[*].id").stream().map(Number::longValue).toList();
    }

    private void feedback(Account user, String type, String areas, Integer rating, String content) {
        jdbc.update("insert into app_feedback (user_id, type, areas, rating, content) values (?, ?, string_to_array(?, ','), ?, ?)",
                userId(user.email()), type, areas, rating, content);
    }

    // ------------------------------------------------------------------ nhật ký

    @Test
    @DisplayName("Nhật ký ghi đủ mọi loại thao tác, mới nhất trước, kèm admin, đối tượng, lý do và IP")
    void logRecordsEveryAction() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        long userId = userId(user.email());
        long conv = openConv(newVerifiedAccount(), user);
        long reporterConv = openConv(newVerifiedAccount(), user);
        assertThat(conv).isNotEqualTo(reporterConv);
        adminPost(admin, "/users/" + userId + "/ban", Json.of("reason", "Quấy rối"));
        adminPost(admin, "/users/" + userId + "/unban", Json.of("reason", "Khiếu nại đúng"));

        var r = adminGet(admin, "/logs");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<String>>at("$.items[*].action")).containsExactly("UNBAN_USER", "BAN_USER");
        assertThat(r.<String>at("$.items[0].targetType")).isEqualTo("USER");
        assertThat(r.<String>at("$.items[0].targetId")).isEqualTo(String.valueOf(userId));
        assertThat(r.<String>at("$.items[0].reason")).isEqualTo("Khiếu nại đúng");
        assertThat(r.<String>at("$.items[1].reason")).isEqualTo("Quấy rối");
        assertThat(r.<Number>at("$.items[0].adminId").longValue()).isEqualTo(userId(admin.email()));
        assertThat(r.<String>at("$.items[0].adminEmail")).isEqualTo(admin.email());
        assertThat(r.<String>at("$.items[0].adminName")).isNotBlank();
        assertThat(r.<String>at("$.items[0].ip")).isNotBlank();
        assertThat(r.<String>at("$.items[0].createdAt")).isNotBlank();
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Xử lý báo cáo hiện trong nhật ký với đối tượng REPORT; lý do để trống thì reason là null")
    void logShowsReportActions() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long id = api.post("/api/reports", Json.of("conversationId", openConv(reporter, reported), "reason", "SPAM"), reporter.accessToken())
                .<Number>at("$.id").longValue();
        adminPost(admin, "/reports/" + id + "/ignore", null);

        var r = adminGet(admin, "/logs");

        assertThat(r.<String>at("$.items[0].action")).isEqualTo("IGNORE_REPORT");
        assertThat(r.<String>at("$.items[0].targetType")).isEqualTo("REPORT");
        assertThat(r.<String>at("$.items[0].targetId")).isEqualTo(String.valueOf(id));
        assertThat(r.<Object>at("$.items[0].reason")).isNull();
    }

    @Test
    @DisplayName("Nhật ký: lọc theo hành động, phân trang bằng before (đủ, không trùng, hasMore đúng)")
    void logFilterAndPagination() {
        var admin = newAdmin();
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            long id = userId(newVerifiedAccount().email());
            users.add(id);
            adminPost(admin, "/users/" + id + "/ban", null);
        }
        adminPost(admin, "/users/" + users.get(0) + "/unban", null);

        assertThat(adminGet(admin, "/logs?action=BAN_USER").<List<String>>at("$.items[*].action")).containsOnly("BAN_USER").hasSize(3);
        assertThat(adminGet(admin, "/logs?action=UNBAN_USER").<List<Object>>at("$.items")).hasSize(1);
        assertThat(adminGet(admin, "/logs?action=RESOLVE_REPORT").<List<Object>>at("$.items")).isEmpty();

        var p1 = adminGet(admin, "/logs?limit=3");
        assertThat(p1.<Boolean>at("$.hasMore")).isTrue();
        long last = ids(p1).get(2);
        var p2 = adminGet(admin, "/logs?limit=3&before=" + last);
        assertThat(p2.<Boolean>at("$.hasMore")).isFalse();
        List<Long> seen = new ArrayList<>(ids(p1));
        seen.addAll(ids(p2));
        assertThat(seen).hasSize(4).doesNotHaveDuplicates().isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    @DisplayName("Nhật ký: tham số sai thì 400; chưa đăng nhập 401; người dùng thường 403")
    void logValidationAndAuthorization() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        for (String bad : new String[] {"?limit=0", "?limit=101", "?action=DELETE_USER", "?before=abc"}) {
            assertThat(adminGet(admin, "/logs" + bad).status()).as(bad).isEqualTo(400);
        }
        assertThat(api.get("/api/admin/logs").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/logs", user.accessToken()).status()).isEqualTo(403);
    }

    // ------------------------------------------------------------------ góp ý

    @Test
    @DisplayName("Góp ý do người dùng gửi từ app hiện ở admin, mới nhất trước, kèm người gửi, loại, khu vực, số sao, nội dung")
    void feedbackFromApp() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        feedback(user, "SUGGESTION", "", 4, "App rất tiện");
        var sent = api.post("/api/feedback", Json.of("type", "BUG", "content", "Cuộc gọi bị rớt khi đổi mạng"), user.accessToken());
        assertThat(sent.status()).isIn(200, 201);

        var r = adminGet(admin, "/feedback");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<String>>at("$.items[*].content")).containsExactly("Cuộc gọi bị rớt khi đổi mạng", "App rất tiện");
        assertThat(r.<String>at("$.items[0].type")).isEqualTo("BUG");
        assertThat(r.<String>at("$.items[0].userEmail")).isEqualTo(user.email());
        assertThat(r.<Number>at("$.items[0].userId").longValue()).isEqualTo(userId(user.email()));
        assertThat(r.<String>at("$.items[0].userName")).isNotBlank();
        assertThat(r.<Object>at("$.items[0].rating")).isNull();
        assertThat(r.<Integer>at("$.items[1].rating")).isEqualTo(4);
        assertThat(r.<List<Object>>at("$.items[1].areas")).isEmpty();
        assertThat(r.<String>at("$.items[0].createdAt")).isNotBlank();
    }

    @Test
    @DisplayName("Ảnh chụp màn hình người dùng đính kèm qua API hiện ở admin (screenshotUrl), góp ý không đính kèm thì null")
    void feedbackShowsScreenshot() throws Exception {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        var withoutShot = api.post("/api/feedback", Json.of("type", "SUGGESTION", "content", "Khong co anh"), user.accessToken());
        var withShot = api.post("/api/feedback", Json.of("type", "BUG", "content", "Co anh chup man hinh"), user.accessToken());
        long id = withShot.<Number>at("$.id").longValue();
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(300, 600, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", png);
        var attached = api.postMultipart("/api/feedback/" + id + "/screenshot", "file", "a.png", "image/png", png.toByteArray(), user.accessToken());
        assertThat(attached.status()).isEqualTo(200);

        var r = adminGet(admin, "/feedback");

        assertThat(withoutShot.status()).isEqualTo(201);
        assertThat(r.<List<String>>at("$.items[*].content")).containsExactly("Co anh chup man hinh", "Khong co anh");
        assertThat(r.<String>at("$.items[0].screenshotUrl")).isEqualTo(attached.<String>at("$.screenshotUrl")).contains("feedback/" + id);
        assertThat(r.<Object>at("$.items[1].screenshotUrl")).isNull();
    }

    @Test
    @DisplayName("Góp ý: lọc theo loại và theo khu vực (khớp khi người dùng có chọn khu vực đó)")
    void feedbackFilters() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        feedback(user, "BUG", "CALL,LOGIN", null, "Lỗi gọi và đăng nhập");
        feedback(user, "BUG", "MATCHING", null, "Lỗi ghép cặp");
        feedback(user, "SUGGESTION", "", 5, "Tuyệt");

        assertThat(adminGet(admin, "/feedback?type=BUG").<List<String>>at("$.items[*].content")).containsExactly("Lỗi ghép cặp", "Lỗi gọi và đăng nhập");
        assertThat(adminGet(admin, "/feedback?type=SUGGESTION").<List<String>>at("$.items[*].content")).containsExactly("Tuyệt");
        assertThat(adminGet(admin, "/feedback?area=LOGIN").<List<String>>at("$.items[*].content")).containsExactly("Lỗi gọi và đăng nhập");
        assertThat(adminGet(admin, "/feedback?area=CALL&type=BUG").<List<String>>at("$.items[*].areas[*]")).containsExactly("CALL", "LOGIN");
        assertThat(adminGet(admin, "/feedback?area=NOTIFICATION").<List<Object>>at("$.items")).isEmpty();
    }

    @Test
    @DisplayName("Góp ý: phân trang bằng before, tham số sai 400, chưa đăng nhập 401, người dùng thường 403")
    void feedbackPaginationValidationAuthorization() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        for (int i = 1; i <= 5; i++) {
            feedback(user, "SUGGESTION", "", null, "góp ý " + i);
        }

        var p1 = adminGet(admin, "/feedback?limit=3");
        var p2 = adminGet(admin, "/feedback?limit=3&before=" + ids(p1).get(2));
        assertThat(p1.<Boolean>at("$.hasMore")).isTrue();
        assertThat(p2.<Boolean>at("$.hasMore")).isFalse();
        assertThat(p1.<List<String>>at("$.items[*].content")).containsExactly("góp ý 5", "góp ý 4", "góp ý 3");
        assertThat(p2.<List<String>>at("$.items[*].content")).containsExactly("góp ý 2", "góp ý 1");

        for (String bad : new String[] {"?limit=0", "?limit=101", "?type=IDEA", "?area=PAYMENT", "?before=abc"}) {
            assertThat(adminGet(admin, "/feedback" + bad).status()).as(bad).isEqualTo(400);
        }
        assertThat(api.get("/api/admin/feedback").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/feedback", user.accessToken()).status()).isEqualTo(403);
    }
}
