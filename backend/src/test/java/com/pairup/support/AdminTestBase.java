package com.pairup.support;

import java.util.Map;

/** Hàm dùng chung cho các test của trang quản trị: tạo tài khoản ADMIN, gọi API admin, đọc cookie refresh. */
public abstract class AdminTestBase extends ChatTestBase {

    protected static final String COOKIE = "pairup_admin_refresh";

    /**
     * Tài khoản mới. Các test admin cần dựng nhiều người trong một test, mà đăng ký (5 lần/giờ/IP) và gửi mã xác nhận (10 lần/giờ/IP) có giới hạn theo IP
     * (mọi test đều chạy từ 127.0.0.1), nên xóa hai bộ đếm đó trước mỗi lần tạo. Giới hạn thật của backend không đổi, đã có test riêng ở phần xác thực.
     */
    @Override
    protected Account newVerifiedAccount() {
        clearRateLimit("rl:register:*");
        clearRateLimit("rl:code-send:*");
        return super.newVerifiedAccount();
    }

    /** Tạo một người dùng rồi nâng lên ADMIN (đăng nhập lại để token mang role ADMIN). Trả tài khoản với token ADMIN. */
    protected Account newAdmin() {
        Account user = newVerifiedAccount();
        jdbc.update("update users set role = 'ADMIN' where email = ?", user.email());
        return login(user, "Admin test");
    }

    /**
     * Một buổi ghép cặp giữa {@code a} (user_a) và {@code b} (user_b), dựng thẳng bằng SQL để chủ động trạng thái, thời gian và thời lượng.
     * {@code durationSeconds} = null nghĩa là không có phòng gọi (call_session). Buổi ENDED kết thúc 10 phút sau khi bắt đầu.
     */
    protected java.util.UUID matchSession(Account a, Account b, String status, String endReason, Integer ratingA, Integer ratingB,
                                          java.time.Instant startedAt, Integer durationSeconds, String topic) {
        java.util.UUID id = java.util.UUID.randomUUID();
        long x = userId(a.email());
        long y = userId(b.email());
        java.time.Instant endedAt = "ENDED".equals(status) ? startedAt.plus(10, java.time.temporal.ChronoUnit.MINUTES) : null;
        jdbc.update("insert into match_session (id, user_a_id, user_b_id, pair_key, topic, status, end_reason, rating_a, rating_b, started_at, ended_at)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, x, y, Math.min(x, y) + ":" + Math.max(x, y), topic, status, endReason,
                ratingA, ratingB, java.sql.Timestamp.from(startedAt), endedAt == null ? null : java.sql.Timestamp.from(endedAt));
        if (durationSeconds != null) {
            jdbc.update("insert into call_session (id, kind, match_session_id, sdk_channel, started_at, ended_at, duration_seconds) values (?, 'MATCH', ?, ?, ?, ?, ?)",
                    java.util.UUID.randomUUID(), id, "pu" + id.toString().replace("-", ""), java.sql.Timestamp.from(startedAt),
                    endedAt == null ? null : java.sql.Timestamp.from(endedAt), durationSeconds);
        }
        return id;
    }

    /**
     * Một cuộc gọi bạn bè (direct_call) từ {@code caller} tới {@code callee}, dựng bằng SQL. Có phòng gọi (call_session) khi {@code durationSeconds} khác null.
     * Cuộc ENDED kết thúc 5 phút sau khi bắt đầu.
     */
    protected java.util.UUID directCall(Account caller, Account callee, String status, java.time.Instant startedAt, Integer durationSeconds) {
        java.util.UUID id = java.util.UUID.randomUUID();
        long conv = openConv(caller, callee);
        java.time.Instant endedAt = "ENDED".equals(status) ? startedAt.plus(5, java.time.temporal.ChronoUnit.MINUTES) : null;
        jdbc.update("insert into direct_call (id, conversation_id, caller_id, callee_id, status, created_at, expires_at, ended_at) values (?, ?, ?, ?, ?, ?, ?, ?)",
                id, conv, userId(caller.email()), userId(callee.email()), status, java.sql.Timestamp.from(startedAt),
                java.sql.Timestamp.from(startedAt.plusSeconds(60)), endedAt == null ? null : java.sql.Timestamp.from(endedAt));
        if (durationSeconds != null) {
            jdbc.update("insert into call_session (id, kind, direct_call_id, sdk_channel, started_at, ended_at, duration_seconds) values (?, 'DIRECT', ?, ?, ?, ?, ?)",
                    java.util.UUID.randomUUID(), id, "pu" + id.toString().replace("-", ""), java.sql.Timestamp.from(startedAt),
                    endedAt == null ? null : java.sql.Timestamp.from(endedAt), durationSeconds);
        }
        return id;
    }

    protected static java.time.Instant ago(long hours) {
        return java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS).minus(hours, java.time.temporal.ChronoUnit.HOURS);
    }

    /** Hai người thành bạn (mở cuộc trò chuyện, a mời, b chấp nhận). Trả mã cuộc trò chuyện. */
    protected long makeFriends(Account a, Account b) {
        long conv = openConv(a, b);
        if (api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status() != 200
                || api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status() != 200) {
            throw new IllegalStateException("Không kết bạn được");
        }
        return conv;
    }

    protected Api.Resp adminGet(Account admin, String path) {
        return api.get("/api/admin" + path, admin.accessToken());
    }

    protected Api.Resp adminPost(Account admin, String path, String json) {
        return api.post("/api/admin" + path, json, admin.accessToken());
    }

    /** Giá trị của cookie refresh admin trong header Set-Cookie của một phản hồi; null nếu không có. */
    protected static String cookieValue(Api.Resp r) {
        for (String header : r.headerValues("Set-Cookie")) {
            if (header.startsWith(COOKIE + "=")) {
                String value = header.substring(COOKIE.length() + 1);
                int end = value.indexOf(';');
                return end < 0 ? value : value.substring(0, end);
            }
        }
        return null;
    }

    /** Toàn bộ dòng Set-Cookie của cookie refresh admin (để kiểm các thuộc tính HttpOnly, SameSite, Path, Max-Age); null nếu không có. */
    protected static String cookieHeader(Api.Resp r) {
        return r.headerValues("Set-Cookie").stream().filter(h -> h.startsWith(COOKIE + "=")).findFirst().orElse(null);
    }

    /** Gọi một API admin kèm cookie refresh (như trình duyệt gửi), không kèm access token. */
    protected Api.Resp withCookie(String method, String path, String cookie) {
        return api.send(method, path, null, null, cookie == null ? Map.of() : Map.of("Cookie", COOKIE + "=" + cookie));
    }
}
