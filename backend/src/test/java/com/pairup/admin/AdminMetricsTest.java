package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import com.pairup.messaging.Queues;
import com.pairup.support.AdminTestBase;
import com.pairup.support.Json;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

/** Số liệu trang tổng quan của admin: tức thời, theo ngày, ghép cặp (kể cả theo giờ), an toàn (kể cả chấm điểm AI), hệ thống (kể cả hàng đợi việc nền). */
class AdminMetricsTest extends AdminTestBase {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired RabbitTemplate rabbit;

    private LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private void activity(Account user, LocalDate day, int secondsHuman, int secondsAi, int sessionsHuman, int sessionsAi) {
        jdbc.update("insert into daily_activity (user_id, activity_date, goal_minutes, seconds_ai, seconds_human, sessions_ai, sessions_human) values (?, ?, 10, ?, ?, ?, ?)",
                userId(user.email()), java.sql.Date.valueOf(day), secondsAi, secondsHuman, sessionsAi, sessionsHuman);
    }

    // ------------------------------------------------------------------ overview

    @Test
    @DisplayName("Tổng quan tức thời: online (mỗi người một lần dù nhiều máy), phiên đang chạy, người chờ ghép, báo cáo chờ, tổng và bị khóa")
    void overview() throws Exception {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var waiting = newVerifiedAccount();
        var reporter = newVerifiedAccount();
        wsConnect(a.accessToken());
        wsConnect(a.accessToken());                       // cùng một người, máy thứ hai
        wsConnect(b.accessToken());
        await().atMost(Duration.ofSeconds(5)).until(() -> wsRegistry.size() == 3);
        matchSession(a, b, "ACTIVE", null, null, null, ago(1), 0, null);
        matchSession(a, b, "ENDED", "END", null, null, ago(3), 60, null);
        directCall(a, b, "ACCEPTED", ago(1), 0);
        directCall(waiting, reporter, "RINGING", ago(1), null);
        assertThat(api.post("/api/match/join", null, waiting.accessToken()).<String>at("$.status")).isEqualTo("WAITING");
        long r1 = api.post("/api/reports", Json.of("conversationId", openConv(reporter, a), "reason", "SPAM"), reporter.accessToken()).<Number>at("$.id").longValue();
        api.post("/api/reports", Json.of("conversationId", openConv(reporter, b), "reason", "SPAM"), reporter.accessToken());
        api.post("/api/reports", Json.of("conversationId", openConv(reporter, waiting), "reason", "OTHER"), reporter.accessToken());
        assertThat(adminPost(admin, "/reports/" + r1 + "/ignore", null).status()).isEqualTo(200);
        jdbc.update("update users set status = 'BANNED' where email = ?", waiting.email());

        var r = adminGet(admin, "/metrics/overview");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.onlineUsers").longValue()).as("a (2 máy) và b").isEqualTo(2);
        assertThat(r.<Number>at("$.activeSessions").longValue()).as("1 buổi ghép ACTIVE + 1 cuộc gọi ACCEPTED, không tính ENDED hay RINGING").isEqualTo(2);
        assertThat(r.<Number>at("$.waitingUsers").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.pendingReports").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.totalUsers").longValue()).isEqualTo(5);
        assertThat(r.<Number>at("$.bannedUsers").longValue()).isEqualTo(1);
    }

    @Test
    @DisplayName("Hệ thống trống: mọi số liệu tức thời bằng 0 (trừ tổng số tài khoản là chính admin)")
    void overviewEmpty() {
        var admin = newAdmin();

        var r = adminGet(admin, "/metrics/overview");

        assertThat(r.<Number>at("$.onlineUsers").longValue()).isZero();
        assertThat(r.<Number>at("$.activeSessions").longValue()).isZero();
        assertThat(r.<Number>at("$.waitingUsers").longValue()).isZero();
        assertThat(r.<Number>at("$.pendingReports").longValue()).isZero();
        assertThat(r.<Number>at("$.totalUsers").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.bannedUsers").longValue()).isZero();
    }

    // ------------------------------------------------------------------ daily

    @Test
    @DisplayName("Theo ngày: đủ mọi ngày (ngày trống toàn 0), cũ đến mới, phần tử cuối là hôm nay; cộng đúng người hoạt động, buổi và phút")
    void daily() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        LocalDate d = today();
        jdbc.update("update users set created_at = ? where email = ?", Timestamp.from(d.minusDays(2).atTime(12, 0).atZone(ZONE).toInstant()), a.email());
        activity(a, d.minusDays(2), 600, 0, 2, 0);       // 10 phút
        activity(b, d.minusDays(2), 90, 0, 1, 0);        // 1,5 phút
        activity(a, d, 300, 120, 1, 1);                  // 5 phút người, 2 phút AI
        activity(b, d, 0, 0, 0, 0);                      // dòng có nhưng không luyện: không tính hoạt động

        var r = adminGet(admin, "/metrics/daily?days=4");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<String>>at("$.days[*].date")).containsExactly(d.minusDays(3).toString(), d.minusDays(2).toString(), d.minusDays(1).toString(), d.toString());
        assertThat(r.<Number>at("$.days[0].newUsers").longValue()).isZero();
        assertThat(r.<Number>at("$.days[0].activeUsers").longValue()).isZero();
        assertThat(r.<Number>at("$.days[1].newUsers").longValue()).as("a được đặt tạo cách đây 2 ngày").isEqualTo(1);
        assertThat(r.<Number>at("$.days[1].activeUsers").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.days[1].sessionsHuman").longValue()).isEqualTo(3);
        assertThat(r.<Number>at("$.days[1].minutesHuman").doubleValue()).isCloseTo(11.5, within(0.001));
        assertThat(r.<Number>at("$.days[2].sessionsHuman").longValue()).isZero();
        assertThat(r.<Number>at("$.days[3].newUsers").longValue()).as("admin, b (a đã lùi ngày)").isEqualTo(2);
        assertThat(r.<Number>at("$.days[3].activeUsers").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.days[3].sessionsAi").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.days[3].minutesAi").doubleValue()).isCloseTo(2.0, within(0.001));
        assertThat(r.<Number>at("$.days[3].minutesHuman").doubleValue()).isCloseTo(5.0, within(0.001));
    }

    @Test
    @DisplayName("Theo ngày: mặc định 7 ngày; days từ 1 đến 90, ngoài khoảng thì 400")
    void dailyRange() {
        var admin = newAdmin();

        assertThat(adminGet(admin, "/metrics/daily").<List<Object>>at("$.days")).hasSize(7);
        assertThat(adminGet(admin, "/metrics/daily?days=1").<List<Object>>at("$.days")).hasSize(1);
        assertThat(adminGet(admin, "/metrics/daily?days=90").<List<Object>>at("$.days")).hasSize(90);
        for (String bad : new String[] {"0", "91", "-3", "abc"}) {
            assertThat(adminGet(admin, "/metrics/daily?days=" + bad).status()).as(bad).isEqualTo(400);
        }
        assertThat(adminGet(admin, "/metrics/daily?days=0").code()).isEqualTo("VALIDATION_ERROR");
    }

    // ------------------------------------------------------------------ matching

    @Test
    @DisplayName("Ghép cặp: tỉ lệ thành công (nói từ 60 giây), Next, rớt mạng, thời lượng trung bình, đánh giá tốt; chỉ tính buổi trong khoảng ngày")
    void matching() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        matchSession(a, b, "ENDED", "END", 1, 1, ago(2), 600, null);         // thành công, 2 đánh giá tốt
        matchSession(a, b, "ENDED", "NEXT", null, null, ago(3), 20, null);   // Next, quá ngắn
        matchSession(a, b, "ENDED", "NEXT", -1, null, ago(4), 30, null);     // Next, 1 đánh giá xấu
        matchSession(a, b, "ENDED", "DISCONNECT", null, null, ago(5), 90, null);   // rớt mạng, thành công
        matchSession(a, b, "ACTIVE", null, null, null, ago(1), 0, null);     // đang diễn ra: tính vào tổng, không tính vào tỉ lệ
        matchSession(a, b, "ENDED", "END", 1, 1, ago(24 * 10), 900, null);   // ngoài khoảng 7 ngày

        var r = adminGet(admin, "/metrics/matching");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.days")).isEqualTo(7);
        assertThat(r.<Number>at("$.sessions").longValue()).isEqualTo(5);
        assertThat(r.<Number>at("$.endedSessions").longValue()).isEqualTo(4);
        assertThat(r.<Number>at("$.successRate").doubleValue()).isEqualTo(0.5);
        assertThat(r.<Number>at("$.nextRate").doubleValue()).isEqualTo(0.5);
        assertThat(r.<Number>at("$.disconnectRate").doubleValue()).isEqualTo(0.25);
        assertThat(r.<Number>at("$.avgDurationSeconds").doubleValue()).isEqualTo(185.0);
        assertThat(r.<Number>at("$.positiveRatingRate").doubleValue()).isCloseTo(0.667, within(0.001));
        assertThat(adminGet(admin, "/metrics/matching?days=30").<Number>at("$.sessions").longValue()).isEqualTo(6);
    }

    /** Một lượt rời hàng đợi, dựng thẳng bằng SQL: đã chờ {@code waitSeconds} giây và rời cách đây {@code leftHoursAgo} giờ. */
    private void queueExit(Account who, String outcome, int waitSeconds, long leftHoursAgo) {
        java.time.Instant left = ago(leftHoursAgo);
        jdbc.update("insert into match_queue_log (user_id, enqueued_at, left_at, outcome) values (?, ?, ?, ?)",
                userId(who.email()), java.sql.Timestamp.from(left.minusSeconds(waitSeconds)), java.sql.Timestamp.from(left), outcome);
    }

    @Test
    @DisplayName("Hàng đợi: thời gian chờ (trung bình, p95) chỉ tính lượt được ghép; tỉ lệ hủy = hủy / mọi lượt đã kết thúc; lượt bị khóa và lượt ngoài khoảng không tính")
    void matchingQueue() {
        var admin = newAdmin();
        var u = newVerifiedAccount();
        for (int wait : new int[] {10, 20, 30, 40, 50}) {
            queueExit(u, "MATCHED", wait, 2);        // chờ 10..50 giây rồi được ghép: trung bình 30, p95 = 40 + 0,8 x (50 - 40) = 48
        }
        queueExit(u, "CANCELLED", 100, 3);           // hủy sau 100 giây: KHÔNG được kéo thời gian chờ ghép lên
        queueExit(u, "CANCELLED", 5, 3);
        queueExit(u, "DISCONNECTED", 200, 4);        // rớt mạng khi chờ: tính vào số lượt, không tính vào thời gian chờ
        queueExit(u, "BANNED", 999, 5);              // bị khóa: không tính vào đâu cả
        queueExit(u, "MATCHED", 900, 24 * 10);       // 10 ngày trước: ngoài khoảng 7 ngày

        var r = adminGet(admin, "/metrics/matching");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.searches").longValue()).as("5 ghép + 2 hủy + 1 rớt mạng").isEqualTo(8);
        assertThat(r.<Number>at("$.avgWaitSeconds").doubleValue()).isEqualTo(30.0);
        assertThat(r.<Number>at("$.p95WaitSeconds").doubleValue()).isEqualTo(48.0);
        assertThat(r.<Number>at("$.cancelRate").doubleValue()).isEqualTo(0.25);
        // mở rộng ra 30 ngày thì lượt 10 ngày trước vào cuộc: 9 lượt, chờ trung bình (150 + 900) / 6 = 175
        var wide = adminGet(admin, "/metrics/matching?days=30");
        assertThat(wide.<Number>at("$.searches").longValue()).isEqualTo(9);
        assertThat(wide.<Number>at("$.avgWaitSeconds").doubleValue()).isEqualTo(175.0);
    }

    @Test
    @DisplayName("Hàng đợi: chỉ có lượt hủy (chưa ai được ghép) thì tỉ lệ hủy là 1 và thời gian chờ là null")
    void matchingQueueOnlyCancelled() {
        var admin = newAdmin();
        var u = newVerifiedAccount();
        queueExit(u, "CANCELLED", 12, 1);

        var r = adminGet(admin, "/metrics/matching");

        assertThat(r.<Number>at("$.searches").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.cancelRate").doubleValue()).isEqualTo(1.0);
        assertThat(r.<Object>at("$.avgWaitSeconds")).isNull();
        assertThat(r.<Object>at("$.p95WaitSeconds")).isNull();
    }

    @Test
    @DisplayName("Ghép cặp chưa có buổi nào: tổng bằng 0 và các tỉ lệ là null (không chia cho 0); days sai thì 400")
    void matchingEmpty() {
        var admin = newAdmin();

        var r = adminGet(admin, "/metrics/matching");

        assertThat(r.<Number>at("$.searches").longValue()).isZero();
        assertThat(r.<Object>at("$.avgWaitSeconds")).isNull();
        assertThat(r.<Object>at("$.p95WaitSeconds")).isNull();
        assertThat(r.<Object>at("$.cancelRate")).isNull();
        assertThat(r.<Number>at("$.sessions").longValue()).isZero();
        assertThat(r.<Object>at("$.successRate")).isNull();
        assertThat(r.<Object>at("$.nextRate")).isNull();
        assertThat(r.<Object>at("$.disconnectRate")).isNull();
        assertThat(r.<Object>at("$.avgDurationSeconds")).isNull();
        assertThat(r.<Object>at("$.positiveRatingRate")).isNull();
        assertThat(adminGet(admin, "/metrics/matching?days=0").status()).isEqualTo(400);
        assertThat(adminGet(admin, "/metrics/matching?days=91").status()).isEqualTo(400);
    }

    // ------------------------------------------------------------------ safety

    @Test
    @DisplayName("An toàn: báo cáo theo lý do và trạng thái (đủ khóa kể cả 0, bỏ báo cáo ngoài khoảng), số lần khóa mỗi ngày đủ mọi ngày")
    void safety() {
        var admin = newAdmin();
        var victim1 = newVerifiedAccount();
        var victim2 = newVerifiedAccount();
        var reporter = newVerifiedAccount();
        var other = newVerifiedAccount();
        long r1 = api.post("/api/reports", Json.of("conversationId", openConv(reporter, victim1), "reason", "INSULT"), reporter.accessToken()).<Number>at("$.id").longValue();
        api.post("/api/reports", Json.of("conversationId", openConv(reporter, victim2), "reason", "INSULT"), reporter.accessToken());
        api.post("/api/reports", Json.of("conversationId", openConv(other, victim1), "reason", "SPAM"), other.accessToken());
        long old = api.post("/api/reports", Json.of("conversationId", openConv(other, victim2), "reason", "OTHER"), other.accessToken()).<Number>at("$.id").longValue();
        jdbc.update("update report set created_at = ? where id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(40))), old);
        assertThat(adminPost(admin, "/reports/" + r1 + "/resolve", null).status()).isEqualTo(200);
        adminPost(admin, "/users/" + userId(victim1.email()) + "/ban", null);
        adminPost(admin, "/users/" + userId(victim2.email()) + "/ban", null);
        jdbc.update("update admin_action_log set created_at = ? where target_id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(2))), String.valueOf(userId(victim2.email())));

        var r = adminGet(admin, "/metrics/safety");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.days")).isEqualTo(30);
        assertThat(r.<Map<String, Object>>at("$.reportsByReason")).containsOnlyKeys("INSULT", "HARASSMENT", "SPAM", "OTHER")
                .containsEntry("INSULT", 2).containsEntry("SPAM", 1).containsEntry("HARASSMENT", 0).containsEntry("OTHER", 0);
        assertThat(r.<Map<String, Object>>at("$.reportsByStatus")).containsEntry("PENDING", 2).containsEntry("RESOLVED", 1).containsEntry("IGNORED", 0);
        assertThat(r.<List<Object>>at("$.bannedByDay")).hasSize(30);
        assertThat(r.<String>at("$.bannedByDay[29].date")).isEqualTo(today().toString());
        assertThat(r.<Number>at("$.bannedByDay[29].count").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.bannedByDay[27].count").longValue()).as("2 ngày trước").isEqualTo(1);
        assertThat(r.<Number>at("$.bannedByDay[28].count").longValue()).isZero();
        assertThat(adminGet(admin, "/metrics/safety?days=1").<List<Object>>at("$.bannedByDay")).hasSize(1);
    }

    @Test
    @DisplayName("An toàn: days ngoài 1 đến 90 thì 400")
    void safetyRange() {
        var admin = newAdmin();

        assertThat(adminGet(admin, "/metrics/safety?days=0").status()).isEqualTo(400);
        assertThat(adminGet(admin, "/metrics/safety?days=91").status()).isEqualTo(400);
        assertThat(adminGet(admin, "/metrics/safety?days=90").status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ sức khỏe máy chủ

    @Test
    @DisplayName("Sức khỏe máy chủ: PostgreSQL và Redis trả lời, bộ nhớ và luồng có giá trị thật, đếm đúng kết nối WebSocket và người online, đếm yêu cầu HTTP")
    void system() throws Exception {
        var admin = newAdmin();
        var u = newVerifiedAccount();
        wsConnect(u.accessToken());
        wsConnect(u.accessToken());                       // một người hai máy: hai kết nối, một người online
        long id = userId(u.email());
        await().atMost(Duration.ofSeconds(10)).until(() -> wsRegistry.countOf(id) == 2);
        adminGet(admin, "/metrics/overview");             // thêm vài yêu cầu để bộ đếm HTTP có số liệu chắc chắn

        var r = adminGet(admin, "/metrics/system");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.uptimeSeconds").longValue()).isGreaterThanOrEqualTo(0);
        assertThat(r.<Number>at("$.memory.heapUsedMb").longValue()).isPositive();
        assertThat(r.<Number>at("$.memory.heapMaxMb").longValue()).isGreaterThanOrEqualTo(r.<Number>at("$.memory.heapUsedMb").longValue());
        assertThat(r.<Number>at("$.liveThreads").intValue()).isPositive();
        assertThat(r.<Boolean>at("$.database.ok")).isTrue();
        assertThat(r.<Number>at("$.database.pingMillis").longValue()).isBetween(0L, 5000L);
        assertThat(r.<Boolean>at("$.redis.ok")).isTrue();
        assertThat(r.<Number>at("$.redis.pingMillis").longValue()).isBetween(0L, 5000L);
        assertThat(r.<Number>at("$.realtime.connections").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.realtime.onlineUsers").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.http.requests").longValue()).as("đã có ít nhất vài yêu cầu (đăng ký, đăng nhập, số liệu)").isGreaterThanOrEqualTo(3);
        assertThat(r.<Number>at("$.http.avgMillis").doubleValue()).isGreaterThanOrEqualTo(0);
        assertThat(r.<Number>at("$.http.serverErrors").longValue()).isGreaterThanOrEqualTo(0);
        // CPU: có thể null trên hệ điều hành không cho đọc, nhưng nếu có thì nằm trong 0 đến 1
        Object cpu = r.<Object>at("$.processCpu");
        if (cpu != null) {
            assertThat(((Number) cpu).doubleValue()).isBetween(0.0, 1.0);
        }
    }

    @Test
    @DisplayName("Sức khỏe máy chủ: bể kết nối cơ sở dữ liệu báo đủ ba số khi bộ đo có (không thì null, không phải 0)")
    void systemPool() {
        var admin = newAdmin();

        var r = adminGet(admin, "/metrics/system");

        Object max = r.<Object>at("$.database.poolMax");
        if (max != null) {
            assertThat(((Number) max).intValue()).isPositive();
            assertThat(((Number) r.<Object>at("$.database.poolActive")).intValue()).isBetween(0, ((Number) max).intValue());
            assertThat(((Number) r.<Object>at("$.database.poolIdle")).intValue()).isBetween(0, ((Number) max).intValue());
        }
    }

    @Test
    @DisplayName("Hàng đợi việc nền: đủ mọi hàng đợi, số việc đang chờ và số việc ở hàng thư chết đúng (hỏi RabbitMQ thật)")
    void systemQueues() {
        var admin = newAdmin();
        rabbitAdmin.purgeQueue(Queues.dlq(Queues.REPORT_TRIAGE), false);
        rabbit.convertAndSend("", Queues.dlq(Queues.REPORT_TRIAGE), "việc lỗi 1");     // gửi thẳng vào hàng thư chết (exchange mặc định, khóa = tên hàng)
        rabbit.convertAndSend("", Queues.dlq(Queues.REPORT_TRIAGE), "việc lỗi 2");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var r = adminGet(admin, "/metrics/system");

            assertThat(r.status()).isEqualTo(200);
            assertThat(r.<List<String>>at("$.queues[*].name")).containsExactlyElementsOf(Queues.ALL);
            assertThat(r.<List<Number>>at("$.queues[?(@.name=='report.triage')].deadLetters").get(0).longValue()).isEqualTo(2);
            for (Object waiting : r.<List<Object>>at("$.queues[*].waiting")) {
                assertThat(waiting).as("mọi hàng đợi đã được tạo nên có số việc chờ").isNotNull();
            }
        });
        rabbitAdmin.purgeQueue(Queues.dlq(Queues.REPORT_TRIAGE), false);
    }

    // ------------------------------------------------------------------ ghép cặp theo giờ

    @Test
    @DisplayName("Ghép cặp theo giờ: đủ 24 giờ; mỗi giờ có số lượt, số được ghép, tỉ lệ tìm được bạn và thời gian chờ (chỉ lượt được ghép); lượt bị khóa và ngoài khoảng không tính")
    void matchingByHour() {
        var admin = newAdmin();
        var u = newVerifiedAccount();
        queueExit(u, "MATCHED", 10, 2);
        queueExit(u, "MATCHED", 20, 2);
        queueExit(u, "MATCHED", 30, 2);
        queueExit(u, "CANCELLED", 100, 2);                // cùng giờ: 4 lượt, 3 được ghép, chờ trung bình 20 giây (lượt hủy không tính)
        queueExit(u, "MATCHED", 45, 5);                   // giờ khác: 1 lượt, được ghép
        queueExit(u, "DISCONNECTED", 8, 9);               // giờ khác nữa: 1 lượt, không được ghép
        queueExit(u, "BANNED", 999, 2);                   // bị khóa: không tính
        queueExit(u, "MATCHED", 900, 24 * 10);            // ngoài khoảng 7 ngày
        int busy = ago(2).atZone(ZONE).getHour();
        int single = ago(5).atZone(ZONE).getHour();
        int dropped = ago(9).atZone(ZONE).getHour();

        var r = adminGet(admin, "/metrics/matching");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<Number>>at("$.byHour[*].hour").stream().map(Number::intValue).toList()).containsExactlyElementsOf(java.util.stream.IntStream.range(0, 24).boxed().toList());
        assertThat(r.<Number>at("$.byHour[" + busy + "].searches").longValue()).isEqualTo(4);
        assertThat(r.<Number>at("$.byHour[" + busy + "].matched").longValue()).isEqualTo(3);
        assertThat(r.<Number>at("$.byHour[" + busy + "].matchRate").doubleValue()).isEqualTo(0.75);
        assertThat(r.<Number>at("$.byHour[" + busy + "].avgWaitSeconds").doubleValue()).isEqualTo(20.0);
        assertThat(r.<Number>at("$.byHour[" + single + "].searches").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.byHour[" + single + "].matchRate").doubleValue()).isEqualTo(1.0);
        assertThat(r.<Number>at("$.byHour[" + single + "].avgWaitSeconds").doubleValue()).isEqualTo(45.0);
        assertThat(r.<Number>at("$.byHour[" + dropped + "].matchRate").doubleValue()).isZero();
        assertThat(r.<Object>at("$.byHour[" + dropped + "].avgWaitSeconds")).as("không lượt nào được ghép nên chưa có thời gian chờ").isNull();
        long total = r.<List<Number>>at("$.byHour[*].searches").stream().mapToLong(Number::longValue).sum();
        assertThat(total).as("tổng các giờ bằng searches").isEqualTo(6).isEqualTo(r.<Number>at("$.searches").longValue());
        int idle = java.util.stream.IntStream.range(0, 24).filter(h -> h != busy && h != single && h != dropped).findFirst().orElseThrow();
        assertThat(r.<Number>at("$.byHour[" + idle + "].searches").longValue()).isZero();
        assertThat(r.<Object>at("$.byHour[" + idle + "].matchRate")).as("giờ trống: không chia cho 0").isNull();
        // mở rộng 30 ngày: lượt 10 ngày trước vào cuộc
        var wide = adminGet(admin, "/metrics/matching?days=30");
        assertThat(wide.<List<Number>>at("$.byHour[*].searches").stream().mapToLong(Number::longValue).sum()).isEqualTo(7);
    }

    @Test
    @DisplayName("Ghép cặp theo giờ: chưa có lượt nào thì vẫn đủ 24 giờ, toàn 0, tỉ lệ và thời gian chờ là null")
    void matchingByHourEmpty() {
        var admin = newAdmin();

        var r = adminGet(admin, "/metrics/matching");

        assertThat(r.<List<Object>>at("$.byHour")).hasSize(24);
        assertThat(r.<List<Number>>at("$.byHour[*].searches").stream().mapToLong(Number::longValue).sum()).isZero();
        assertThat(r.<List<Object>>at("$.byHour[*].matchRate")).containsOnlyNulls();
        assertThat(r.<List<Object>>at("$.byHour[*].avgWaitSeconds")).containsOnlyNulls();
    }

    // ------------------------------------------------------------------ an toàn: báo cáo theo ngày và chấm điểm AI

    private long reportBy(Account reporter, Account reported) {
        return api.post("/api/reports", Json.of("conversationId", openConv(reporter, reported), "reason", "INSULT"), reporter.accessToken()).<Number>at("$.id").longValue();
    }

    @Test
    @DisplayName("An toàn: số báo cáo mỗi ngày (đủ mọi ngày, cũ đến mới, bỏ báo cáo ngoài khoảng)")
    void safetyReportsByDay() {
        var admin = newAdmin();
        var victim = newVerifiedAccount();
        long a = reportBy(newVerifiedAccount(), victim);
        long b = reportBy(newVerifiedAccount(), victim);
        long c = reportBy(newVerifiedAccount(), victim);
        long old = reportBy(newVerifiedAccount(), victim);
        jdbc.update("update report set created_at = ? where id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(2))), c);
        jdbc.update("update report set created_at = ? where id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(40))), old);

        var r = adminGet(admin, "/metrics/safety");

        assertThat(r.<List<Object>>at("$.reportsByDay")).hasSize(30);
        assertThat(r.<String>at("$.reportsByDay[29].date")).isEqualTo(today().toString());
        assertThat(r.<Number>at("$.reportsByDay[29].count").longValue()).as("hôm nay: " + a + ", " + b).isEqualTo(2);
        assertThat(r.<Number>at("$.reportsByDay[27].count").longValue()).as("2 ngày trước").isEqualTo(1);
        assertThat(r.<Number>at("$.reportsByDay[28].count").longValue()).isZero();
        assertThat(r.<List<Number>>at("$.reportsByDay[*].count").stream().mapToLong(Number::longValue).sum()).as("báo cáo 40 ngày trước không tính").isEqualTo(3);
        assertThat(adminGet(admin, "/metrics/safety?days=1").<List<Object>>at("$.reportsByDay")).hasSize(1);
    }

    @Test
    @DisplayName("An toàn: chấm điểm AI: đếm báo cáo theo trạng thái chấm, tỉ lệ báo cáo TOXIC, tỉ lệ TIN độc hại (cộng số tin của báo cáo đã chấm xong)")
    void safetyAiTriage() {
        var admin = newAdmin();
        var victim = newVerifiedAccount();
        long toxic = reportBy(newVerifiedAccount(), victim);
        long clean = reportBy(newVerifiedAccount(), victim);
        long failed = reportBy(newVerifiedAccount(), victim);
        long pending = reportBy(newVerifiedAccount(), victim);
        reportBy(newVerifiedAccount(), victim);                         // còn lại: NONE
        long oldDone = reportBy(newVerifiedAccount(), victim);
        jdbc.update("update report set ai_status = 'DONE', ai_label = 'TOXIC', ai_score = 0.9, ai_messages_scored = 10, ai_messages_toxic = 3 where id = ?", toxic);
        jdbc.update("update report set ai_status = 'DONE', ai_label = 'OK', ai_score = 0.1, ai_messages_scored = 5, ai_messages_toxic = 0 where id = ?", clean);
        jdbc.update("update report set ai_status = 'FAILED', ai_messages_scored = 9, ai_messages_toxic = 9 where id = ?", failed);   // số đếm sót lại của báo cáo chưa DONE (không có thật, nhưng không được cộng)
        jdbc.update("update report set ai_status = 'PENDING' where id = ?", pending);
        jdbc.update("update report set ai_status = 'DONE', ai_label = 'TOXIC', ai_score = 1, ai_messages_scored = 50, ai_messages_toxic = 50, created_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(40))), oldDone);   // ngoài khoảng: không được cộng

        var r = adminGet(admin, "/metrics/safety");

        assertThat(r.<Number>at("$.ai.done").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.ai.pending").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.ai.failed").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.ai.none").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.ai.toxicReports").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.ai.toxicReportRate").doubleValue()).isEqualTo(0.5);
        assertThat(r.<Number>at("$.ai.scoredMessages").longValue()).isEqualTo(15);
        assertThat(r.<Number>at("$.ai.toxicMessages").longValue()).isEqualTo(3);
        assertThat(r.<Number>at("$.ai.toxicMessageRate").doubleValue()).isEqualTo(0.2);
    }

    @Test
    @DisplayName("An toàn: chưa có báo cáo nào được chấm thì mọi số đếm là 0 và các tỉ lệ là null (không chia cho 0)")
    void safetyAiEmpty() {
        var admin = newAdmin();

        var r = adminGet(admin, "/metrics/safety");

        assertThat(r.<Number>at("$.ai.done").longValue()).isZero();
        assertThat(r.<Number>at("$.ai.scoredMessages").longValue()).isZero();
        assertThat(r.<Object>at("$.ai.toxicReportRate")).isNull();
        assertThat(r.<Object>at("$.ai.toxicMessageRate")).isNull();
        assertThat(r.<List<Number>>at("$.reportsByDay[*].count").stream().mapToLong(Number::longValue).sum()).isZero();
    }

    // ------------------------------------------------------------------ phân quyền

    @Test
    @DisplayName("Chưa đăng nhập 401, người dùng thường 403 ở mọi API số liệu")
    void authorization() {
        var user = newVerifiedAccount();

        for (String path : new String[] {"overview", "daily", "matching", "safety", "system"}) {
            assertThat(api.get("/api/admin/metrics/" + path).status()).as(path).isEqualTo(401);
            assertThat(api.get("/api/admin/metrics/" + path, user.accessToken()).status()).as(path).isEqualTo(403);
        }
    }
}
