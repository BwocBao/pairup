package com.pairup.demo;

import com.pairup.chat.entity.Conversation;
import com.pairup.notification.repository.NotificationRepository;
import com.pairup.progress.service.GoalCalendar;
import com.pairup.progress.service.LevelHistoryService;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * DỮ LIỆU DEMO: nạp sẵn tài khoản, bạn bè, tin nhắn và thông báo để hai người cầm hai máy đăng nhập là thử được ngay (chat, kết bạn, gọi video),
 * không phải đăng ký (đăng ký cần mã gửi qua email) cũng không phải ghép cặp (app chưa có màn ghép cặp).
 *
 * CHỈ CHẠY KHI đặt DEMO_SEED=true (mặc định false, nên bộ test và môi trường thật không bao giờ có tài khoản này: mật khẩu demo là công khai).
 * Chạy MỘT LẦN lúc khởi động: đã có tài khoản an@pairup.test thì bỏ qua cả bộ (khởi động lại không nhân đôi dữ liệu, cũng không ghi đè
 * thứ người dùng đã thử). Muốn nạp lại từ đầu thì xóa dữ liệu (docker compose down -v) rồi chạy lại.
 *
 * HAI TÀI KHOẢN ĐỂ HAI NGƯỜI THỬ VỚI NHAU (đã là bạn của nhau, có sẵn đoạn chat, gọi video được):
 *   an@pairup.test   và   binh@pairup.test      mật khẩu chung: {@value #PASSWORD}
 * BA TÀI KHOẢN "NGƯỜI THẬT" để danh sách không trống và để thử các trạng thái (họ không tự trả lời, không nhận cuộc gọi):
 *   linh@pairup.test (đã là bạn của An), minh@pairup.test (chưa là bạn), hana@pairup.test (đang chờ An chấp nhận lời mời).
 */
@Component
@ConditionalOnProperty(prefix = "pairup.demo", name = "seed-enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    static final String PASSWORD = "Demo1234";
    private static final String DOMAIN = "@pairup.test";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final NotificationRepository notifications;
    private final JdbcTemplate jdbc;
    private final LevelHistoryService levelHistory;
    private final GoalCalendar calendar;

    public DemoDataSeeder(UserRepository users, PasswordEncoder passwordEncoder, NotificationRepository notifications, JdbcTemplate jdbc,
                          LevelHistoryService levelHistory, GoalCalendar calendar) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.levelHistory = levelHistory;
        this.calendar = calendar;
    }

    /** Một tin trong đoạn chat: ai gửi, nội dung, cách đây bao nhiêu phút, người nhận đã đọc chưa. Các tin xếp từ CŨ tới MỚI. */
    private record Line(User from, String text, int minutesAgo, boolean read) {
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.findByEmail("an" + DOMAIN).isPresent()) {
            log.info("[DEMO] Đã có dữ liệu demo, bỏ qua (xóa dữ liệu bằng 'docker compose down -v' nếu muốn nạp lại từ đầu)");
            return;
        }
        // BCrypt chậm có chủ đích (~0,3 giây), băm MỘT lần dùng chung cho cả bộ tài khoản demo
        String hash = passwordEncoder.encode(PASSWORD);
        User an = user("an", "An Nguyen", "B1", List.of("DAILY", "TRAVEL"), hash);
        User binh = user("binh", "Binh Tran", "B1", List.of("WORK", "FUN"), hash);
        User linh = user("linh", "Linh Pham", "A1", List.of("DAILY"), hash);
        User minh = user("minh", "Minh Le", "C1", List.of("EXAM", "WORK"), hash);
        User hana = user("hana", "Hana Vo", "B1", List.of("TRAVEL", "FUN"), hash);

        // An và Binh: đã là bạn (gọi video được), đoạn chat dài; tin cuối của Binh chưa được An đọc
        long anBinh = conversation(an, binh, "FRIENDS", null, false, 5 * 24 * 60);
        chat(anBinh, List.of(
                new Line(an, "Hi Binh! Thanks for adding me as a friend.", 3 * 24 * 60, true),
                new Line(binh, "Hey An! Nice to talk to you again. How was your week?", 3 * 24 * 60 - 5, true),
                new Line(an, "Pretty good. I practiced ordering food at a restaurant yesterday.", 3 * 24 * 60 - 12, true),
                new Line(binh, "That sounds useful! Do you want to practice together tonight?", 3 * 24 * 60 - 20, true),
                new Line(an, "Sure, let's do a video call at 8 pm.", 3 * 24 * 60 - 25, true),
                new Line(binh, "Great. I will call you after dinner.", 3 * 24 * 60 - 30, true),
                new Line(binh, "Are you free for a short practice call now?", 40, false)));
        notifications.add(an.getId(), "FRIEND_ACCEPTED", binh.getId(), anBinh);
        notifications.add(binh.getId(), "FRIEND_ACCEPTED", an.getId(), anBinh);

        // An và Linh: đã là bạn, Linh nhắn hai tin chưa đọc, và có một cuộc gọi lỡ để thử "Mời luyện lại"
        long anLinh = conversation(an, linh, "FRIENDS", null, true, 2 * 24 * 60);
        chat(anLinh, List.of(
                new Line(linh, "Hello An, I am Linh. Nice to meet you!", 2 * 24 * 60 - 10, true),
                new Line(an, "Hi Linh! Where are you from?", 2 * 24 * 60 - 15, true),
                new Line(linh, "I am from Da Nang. I love talking about travel.", 120, false),
                new Line(linh, "Call me when you are free, we can practice speaking.", 118, false)));
        notifications.add(an.getId(), "FRIEND_ACCEPTED", linh.getId(), anLinh);
        notifications.add(an.getId(), "MISSED_CALL", linh.getId(), anLinh);

        // An và Minh: chưa là bạn, để thử nút "Kết bạn" trong chat
        long anMinh = conversation(an, minh, "NONE", null, true, 24 * 60);
        chat(anMinh, List.of(
                new Line(minh, "Hi, we just practiced together. Your English is great!", 6 * 60, true),
                new Line(an, "Thank you Minh, yours too.", 6 * 60 - 3, true),
                new Line(minh, "Maybe we can practice again next week.", 5 * 60, false)));

        // Hana đã gửi lời mời cho An: hiện ở tab Thông báo với hai nút Chấp nhận / Từ chối, và thanh kết bạn trong chat
        long anHana = conversation(an, hana, "REQUESTED", hana, true, 3 * 60);
        chat(anHana, List.of(new Line(hana, "Hi An! I would like to be your practice friend.", 2 * 60, false)));
        notifications.add(an.getId(), "FRIEND_REQUEST", hana.getId(), anHana);

        // Binh và Hana: đã là bạn, để danh sách tin nhắn của Binh không chỉ có mình An
        long binhHana = conversation(binh, hana, "FRIENDS", null, true, 4 * 24 * 60);
        chat(binhHana, List.of(
                new Line(hana, "Hi Binh, do you like watching movies?", 4 * 24 * 60 - 30, true),
                new Line(binh, "Yes, mostly comedies. What about you?", 4 * 24 * 60 - 40, true),
                new Line(hana, "I like thrillers. Let's talk about our favourite films!", 8 * 60, false)));
        notifications.add(binh.getId(), "FRIEND_ACCEPTED", hana.getId(), binhHana);

        // Tiến bộ: An đã luyện 6 ngày liền (chưa đủ chuỗi 7 ngày) và hôm nay mới nói 4 phút, Binh 3 ngày liền
        practice(an, 6, 240);
        practice(binh, 3, 0);

        log.info("[DEMO] Đã nạp dữ liệu demo. Đăng nhập bằng an{} hoặc binh{} (mật khẩu {}); hai tài khoản này đã là bạn của nhau.", DOMAIN, DOMAIN, PASSWORD);
    }

    /** Tạo tài khoản ĐÃ xác nhận email (đăng nhập được ngay, không cần mã). */
    private User user(String name, String displayName, String level, List<String> goals, String passwordHash) {
        User u = new User();
        u.setEmail(name + DOMAIN);
        u.setPasswordHash(passwordHash);
        u.setDisplayName(displayName);
        u.setLevel(level);
        u.getGoals().addAll(goals);
        u.setEmailVerified(true);
        // tài khoản "đã dùng 2 tuần": mốc trình độ lùi về 14 ngày trước để màn Tiến bộ có số phút và chuỗi ngày từ dữ liệu luyện tập demo bên dưới
        u.setCreatedAt(Instant.now().minus(14, ChronoUnit.DAYS));
        u.setLevelChangedAt(u.getCreatedAt());
        User saved = users.save(u);
        levelHistory.recordInitial(saved);
        return saved;
    }

    /**
     * Dữ liệu luyện tập của một người trong {@code reachedDays} ngày liền trước hôm nay (đạt mục tiêu 10 phút mỗi ngày: 5 phút với người, 5 phút với AI),
     * kèm một phần hôm nay chưa đạt. Cập nhật luôn chuỗi ngày trên hồ sơ (các cột này chỉ ghi được bằng SQL, xem User.streakCurrent).
     */
    private void practice(User u, int reachedDays, int todayHumanSeconds) {
        LocalDate today = calendar.today();
        for (int d = reachedDays; d >= 1; d--) {
            jdbc.update("insert into daily_activity (user_id, activity_date, goal_minutes, seconds_ai, seconds_human, sessions_ai, sessions_human, goal_reached)"
                    + " values (?, ?, 10, 300, 300, 1, 1, true)", u.getId(), java.sql.Date.valueOf(today.minusDays(d)));
        }
        if (todayHumanSeconds > 0) {
            jdbc.update("insert into daily_activity (user_id, activity_date, goal_minutes, seconds_ai, seconds_human, sessions_ai, sessions_human, goal_reached)"
                    + " values (?, ?, 10, 0, ?, 0, 1, false)", u.getId(), java.sql.Date.valueOf(today), todayHumanSeconds);
        }
        jdbc.update("update users set streak_current = ?, streak_best = ?, last_goal_date = ? where id = ?",
                reachedDays, reachedDays, java.sql.Date.valueOf(today.minusDays(1)), u.getId());
    }

    /**
     * Tạo cuộc trò chuyện giữa hai người (cặp luôn lưu số nhỏ trước, CSDL bắt buộc). {@code fromMatch} = true giống cuộc trò chuyện sinh ra từ
     * buổi ghép cặp: bị ẩn khỏi danh sách nếu chưa có tin và chưa kết bạn (ở đây mọi cuộc đều có tin nên đều hiện).
     * {@code requestedBy} chỉ dùng khi trạng thái là REQUESTED (người gửi lời mời đang chờ).
     */
    private long conversation(User x, User y, String friendStatus, User requestedBy, boolean fromMatch, int createdMinutesAgo) {
        long a = Math.min(x.getId(), y.getId());
        long b = Math.max(x.getId(), y.getId());
        Instant created = Instant.now().minus(createdMinutesAgo, ChronoUnit.MINUTES);
        Timestamp friendsSince = "FRIENDS".equals(friendStatus) ? Timestamp.from(created) : null;
        Long id = jdbc.queryForObject(
                "insert into conversation (user_a_id, user_b_id, pair_key, friend_status, requested_by, friends_since, from_match, created_at)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?) returning id",
                Long.class, a, b, Conversation.pairKey(a, b), friendStatus, requestedBy == null ? null : requestedBy.getId(),
                friendsSince, fromMatch, Timestamp.from(created));
        return id;
    }

    /** Ghi các tin theo thứ tự cũ tới mới (mã tin tăng dần), rồi đặt mốc "tin mới nhất" của cuộc trò chuyện. */
    private void chat(long conversationId, List<Line> lines) {
        Instant last = null;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            Instant at = Instant.now().minus(l.minutesAgo(), ChronoUnit.MINUTES);
            jdbc.update("insert into direct_message (conversation_id, sender_id, content, client_msg_id, created_at, read_at) values (?, ?, ?, ?, ?, ?)",
                    conversationId, l.from().getId(), l.text(), "seed-" + conversationId + "-" + i, Timestamp.from(at),
                    l.read() ? Timestamp.from(at.plusSeconds(60)) : null);
            last = at;
        }
        if (last != null) {
            jdbc.update("update conversation set last_message_at = ? where id = ?", Timestamp.from(last), conversationId);
        }
    }
}
