package com.pairup.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.notification.repository.NotificationRepository;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import com.pairup.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bộ nạp dữ liệu demo (DemoDataSeeder). Bean này chỉ có khi pairup.demo.seed-enabled=true nên test tự dựng nó rồi chạy trong một giao dịch
 * (giống lúc khởi động thật), sau đó kiểm bằng API THẬT: đăng nhập được ngay, đã là bạn, có sẵn tin và thông báo; chạy lần hai không nhân đôi.
 */
class DemoDataSeederTest extends IntegrationTest {

    @Autowired private UserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private NotificationRepository notifications;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.pairup.progress.service.LevelHistoryService levelHistory;
    @Autowired private com.pairup.progress.service.GoalCalendar calendar;
    @Autowired private PlatformTransactionManager transactionManager;

    private void seed() {
        DemoDataSeeder seeder = new DemoDataSeeder(users, passwordEncoder, notifications, jdbc, levelHistory, calendar);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> seeder.run(null));
    }

    private String login(String email) {
        var r = api.post("/api/auth/login", Json.of("email", email, "password", DemoDataSeeder.PASSWORD, "deviceName", "test"));
        assertThat(r.status()).as("đăng nhập %s", email).isEqualTo(200);
        return r.at("$.accessToken");
    }

    @Test
    @DisplayName("An và Binh đăng nhập được ngay (đã xác nhận email), đã là bạn của nhau và có sẵn đoạn chat")
    void twoTestersAreFriendsWithHistory() {
        seed();

        String an = login("an@pairup.test");
        String binh = login("binh@pairup.test");

        var anList = api.get("/api/conversations", an);
        assertThat(anList.status()).isEqualTo(200);
        List<String> friendsOfAn = anList.at("$[?(@.friendStatus=='FRIENDS')].peer.displayName");
        assertThat(friendsOfAn).containsExactlyInAnyOrder("Binh Tran", "Linh Pham");
        assertThat(anList.<List<String>>at("$[?(@.friendStatus=='NONE')].peer.displayName")).containsExactly("Minh Le");
        assertThat(anList.<List<String>>at("$[?(@.friendStatus=='REQUEST_RECEIVED')].peer.displayName")).containsExactly("Hana Vo");

        List<String> friendsOfBinh = api.get("/api/conversations", binh).at("$[?(@.friendStatus=='FRIENDS')].peer.displayName");
        assertThat(friendsOfBinh).containsExactlyInAnyOrder("An Nguyen", "Hana Vo");

        // lịch sử chat của An với Binh đọc được qua API, tin cuối của Binh chưa đọc
        long anBinh = ((Number) anList.<List<Object>>at("$[?(@.peer.displayName=='Binh Tran')].id").get(0)).longValue();
        var history = api.get("/api/conversations/" + anBinh + "/messages", an);
        assertThat(history.status()).isEqualTo(200);
        assertThat(history.<List<Object>>at("$.messages")).hasSize(7);
    }

    @Test
    @DisplayName("An có lời mời kết bạn của Hana đang chờ, cuộc gọi lỡ của Linh và hai thông báo kết bạn")
    void notificationsAreSeeded() {
        seed();

        var list = api.get("/api/notifications", login("an@pairup.test"));
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.<List<String>>at("$.items[*].type"))
                .containsExactlyInAnyOrder("FRIEND_REQUEST", "MISSED_CALL", "FRIEND_ACCEPTED", "FRIEND_ACCEPTED");
    }

    @Test
    @DisplayName("Màn Tiến bộ của tài khoản demo có số liệu: An chuỗi 6 ngày, đang nói dở hôm nay; hành trình trình độ có một bước khởi đầu")
    void progressIsSeeded() {
        seed();

        String an = login("an@pairup.test");
        var progress = api.get("/api/progress", an);

        assertThat(progress.status()).isEqualTo(200);
        assertThat(progress.<Integer>at("$.streak.current")).isEqualTo(6);
        assertThat(progress.<String>at("$.today.state")).isEqualTo("IN_PROGRESS");
        assertThat(progress.<Integer>at("$.level.streak.current")).isEqualTo(6);
        assertThat(progress.<Integer>at("$.level.minutes.current")).as("6 ngày x 10 phút + 4 phút hôm nay").isEqualTo(64);
        assertThat(progress.<String>at("$.level.nextLevel")).isEqualTo("B2");

        var levels = api.get("/api/users/me/level-history", an);
        assertThat(levels.<List<String>>at("$.entries[*].toLevel")).containsExactly("B1");
        assertThat(api.get("/api/progress", login("binh@pairup.test")).<Integer>at("$.streak.current")).isEqualTo(3);
    }

    @Test
    @DisplayName("Chạy lần hai (khởi động lại) bỏ qua, không nhân đôi tài khoản, cuộc trò chuyện, tin nhắn hay thông báo")
    void secondRunIsSkipped() {
        seed();
        int users1 = count("users");
        int convs1 = count("conversation");
        int msgs1 = count("direct_message");
        int notifs1 = count("notification");

        seed();

        assertThat(count("users")).isEqualTo(users1).isEqualTo(5);
        assertThat(count("conversation")).isEqualTo(convs1).isEqualTo(5);
        assertThat(count("direct_message")).isEqualTo(msgs1).isEqualTo(18);
        assertThat(count("notification")).isEqualTo(notifs1).isEqualTo(6);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
