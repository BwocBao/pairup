package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.AdminTestBase;
import com.pairup.support.Json;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Xác thực của web admin: đăng nhập, làm mới bằng cookie, đăng xuất, phân quyền /api/admin/** và CORS. */
class AdminAuthTest extends AdminTestBase {

    private com.pairup.support.Api.Resp login(String email, String password) {
        return api.post("/api/admin/auth/login", Json.of("email", email, "password", password));
    }

    // ------------------------------------------------------------------ đăng nhập

    @Test
    @DisplayName("Đăng nhập admin: nhận access token, refresh token chỉ nằm trong cookie HttpOnly, SameSite=Strict, Path hẹp, KHÔNG có trong nội dung")
    void loginSetsSecureCookie() {
        var admin = newAdmin();

        var r = login(admin.email(), admin.password());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.accessToken")).isNotBlank();
        assertThat(r.<Number>at("$.expiresIn").longValue()).isEqualTo(900);
        assertThat(r.<String>at("$.admin.email")).isEqualTo(admin.email());
        assertThat(r.has("$.refreshToken")).as("refresh token không được lộ trong nội dung").isFalse();
        String cookie = cookieHeader(r);
        assertThat(cookie).isNotNull();
        assertThat(cookie).contains("HttpOnly").contains("SameSite=Strict").contains("Path=/api/admin/auth").contains("Max-Age=43200");
        assertThat(cookie).as("chạy HTTP khi test nên chưa có Secure").doesNotContain("Secure");
        assertThat(cookieValue(r)).hasSizeGreaterThan(20);
    }

    @Test
    @DisplayName("Người dùng thường nhập đúng mật khẩu vẫn nhận 401 INVALID_CREDENTIALS, giống sai mật khẩu (không lộ email nào là admin), và không có cookie")
    void regularUserCannotLogin() {
        var user = newVerifiedAccount();

        var asUser = login(user.email(), user.password());
        var wrongPassword = login(user.email(), "Sai-mat-khau-1");

        assertThat(asUser.status()).isEqualTo(401);
        assertThat(asUser.code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(asUser.message()).isEqualTo(wrongPassword.message());
        assertThat(cookieHeader(asUser)).isNull();
    }

    @Test
    @DisplayName("Email không tồn tại: 401 INVALID_CREDENTIALS; thiếu mật khẩu: 400 VALIDATION_ERROR")
    void invalidLogins() {
        assertThat(login("khong-co@test.com", "Abcd1234").code()).isEqualTo("INVALID_CREDENTIALS");
        var r = api.post("/api/admin/auth/login", Json.of("email", "a@test.com"));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("Admin bị khóa không đăng nhập được: 403 ACCOUNT_BANNED")
    void bannedAdminCannotLogin() {
        var admin = newAdmin();
        jdbc.update("update users set status = 'BANNED' where email = ?", admin.email());

        var r = login(admin.email(), admin.password());

        assertThat(r.status()).isEqualTo(403);
        assertThat(r.code()).isEqualTo("ACCOUNT_BANNED");
    }

    @Test
    @DisplayName("Đăng nhập ghi lần đăng nhập gần nhất, và thiết bị kèm User-Agent và IP của phiên")
    void loginRecordsLastLoginAndDevice() {
        var admin = newAdmin();           // newAdmin đã đăng nhập một lần qua API thường
        long id = userId(admin.email());

        var r = api.send("POST", "/api/admin/auth/login", Json.of("email", admin.email(), "password", admin.password(), "deviceName", "Chrome"),
                null, Map.of("User-Agent", "Mozilla/5.0 test-browser"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select last_login_at is not null from users where id = ?", Boolean.class, id)).isTrue();
        var row = jdbc.queryForMap("select device_name, device_info, ip from refresh_token where user_id = ? order by id desc limit 1", id);
        assertThat(row.get("device_name")).isEqualTo("Chrome");
        assertThat(row.get("device_info")).isEqualTo("Mozilla/5.0 test-browser");
        assertThat((String) row.get("ip")).isNotBlank();
    }

    // ------------------------------------------------------------------ phân quyền

    @Test
    @DisplayName("API admin: chưa đăng nhập 401, người dùng thường 403, admin 200")
    void authorizationByRole() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        assertThat(api.get("/api/admin/users").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/users", user.accessToken()).status()).isEqualTo(403);
        assertThat(adminGet(admin, "/users").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Token admin dùng được cả API của app (cùng cơ chế token)")
    void adminTokenWorksOnUserApi() {
        var admin = newAdmin();

        assertThat(me(admin.accessToken()).status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ làm mới và đăng xuất

    @Test
    @DisplayName("Làm mới bằng cookie: access token mới và cookie refresh MỚI (xoay vòng); token mới dùng được")
    void refreshRotatesCookie() {
        var admin = newAdmin();
        String first = cookieValue(login(admin.email(), admin.password()));

        var r = withCookie("POST", "/api/admin/auth/refresh", first);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.admin.email")).isEqualTo(admin.email());
        String second = cookieValue(r);
        assertThat(second).isNotBlank().isNotEqualTo(first);
        assertThat(api.get("/api/admin/users", r.<String>at("$.accessToken")).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Làm mới không có cookie hoặc cookie lạ: 401 INVALID_REFRESH")
    void refreshWithoutValidCookie() {
        assertThat(withCookie("POST", "/api/admin/auth/refresh", null).code()).isEqualTo("INVALID_REFRESH");
        assertThat(withCookie("POST", "/api/admin/auth/refresh", "khong-phai-token").code()).isEqualTo("INVALID_REFRESH");
    }

    @Test
    @DisplayName("Refresh token của người dùng thường không làm mới được ở API admin (và phiên đó bị thu hồi)")
    void refreshRejectsNonAdmin() {
        var user = newVerifiedAccount();

        var r = withCookie("POST", "/api/admin/auth/refresh", user.refreshToken());

        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("INVALID_REFRESH");
        assertThat(refresh(user.refreshToken()).status()).as("phiên app của họ cũng bị thu hồi").isEqualTo(401);
    }

    @Test
    @DisplayName("Admin bị hạ quyền thì không làm mới được nữa: 401, phiên bị thu hồi")
    void demotedAdminCannotRefresh() {
        var admin = newAdmin();
        String cookie = cookieValue(login(admin.email(), admin.password()));
        jdbc.update("update users set role = 'USER' where email = ?", admin.email());

        var r = withCookie("POST", "/api/admin/auth/refresh", cookie);

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Đăng xuất: 204, cookie bị xóa (Max-Age=0), cookie cũ không làm mới được nữa và access token đang cầm bị chặn ngay")
    void logoutRevokesSession() {
        var admin = newAdmin();
        var session = login(admin.email(), admin.password());
        String cookie = cookieValue(session);
        String accessToken = session.at("$.accessToken");
        assertThat(api.get("/api/admin/users", accessToken).status()).isEqualTo(200);

        var out = withCookie("POST", "/api/admin/auth/logout", cookie);

        assertThat(out.status()).isEqualTo(204);
        assertThat(cookieHeader(out)).contains("Max-Age=0");
        assertThat(withCookie("POST", "/api/admin/auth/refresh", cookie).status()).isEqualTo(401);
        assertThat(api.get("/api/admin/users", accessToken).status()).as("access token bị chặn ngay, không chờ 15 phút").isEqualTo(401);
    }

    @Test
    @DisplayName("Đăng xuất không có cookie vẫn 204 (lặp lại vô hại)")
    void logoutWithoutCookie() {
        assertThat(withCookie("POST", "/api/admin/auth/logout", null).status()).isEqualTo(204);
    }

    // ------------------------------------------------------------------ CORS

    @Test
    @DisplayName("CORS: đúng địa chỉ web admin được phép (kèm gửi cookie); địa chỉ lạ không được cấp phép")
    void cors() {
        var allowed = api.send("OPTIONS", "/api/admin/users", null, null, Map.of(
                "Origin", "http://localhost:5173", "Access-Control-Request-Method", "GET", "Access-Control-Request-Headers", "authorization"));
        var foreign = api.send("OPTIONS", "/api/admin/users", null, null, Map.of(
                "Origin", "http://evil.example", "Access-Control-Request-Method", "GET", "Access-Control-Request-Headers", "authorization"));

        assertThat(allowed.status()).isEqualTo(200);
        assertThat(allowed.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:5173");
        assertThat(allowed.header("Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(foreign.header("Access-Control-Allow-Origin")).isNull();
        assertThat(foreign.status()).isEqualTo(403);
    }

    @Test
    @DisplayName("CORS chỉ áp dụng cho /api/admin/**: API của app không cấp phép địa chỉ web admin")
    void corsDoesNotApplyToUserApi() {
        var r = api.send("OPTIONS", "/api/users/me", null, null, Map.of("Origin", "http://localhost:5173", "Access-Control-Request-Method", "GET"));

        assertThat(r.header("Access-Control-Allow-Origin")).isNull();
    }
}
