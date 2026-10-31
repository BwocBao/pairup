package com.pairup.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.reference.ApiModels.ApiError;
import com.pairup.reference.ApiModels.AuthResponse;
import com.pairup.reference.ApiModels.ChangePasswordRequest;
import com.pairup.reference.ApiModels.Conversation;
import com.pairup.reference.ApiModels.DevPracticeRequest;
import com.pairup.reference.ApiModels.EmailRequest;
import com.pairup.reference.ApiModels.GoalToday;
import com.pairup.reference.ApiModels.LoginRequest;
import com.pairup.reference.ApiModels.MarkReadRequest;
import com.pairup.reference.ApiModels.MessagePage;
import com.pairup.reference.ApiModels.RegisterRequest;
import com.pairup.reference.ApiModels.ResetPasswordRequest;
import com.pairup.reference.ApiModels.Session;
import com.pairup.reference.ApiModels.Settings;
import com.pairup.reference.ApiModels.UpdateProfileRequest;
import com.pairup.reference.ApiModels.UpdateSettingsRequest;
import com.pairup.reference.ApiModels.User;
import com.pairup.reference.ApiModels.VerifyEmailRequest;
import com.pairup.reference.ApiModels.VerifyResetCodeRequest;
import com.pairup.reference.PairUpAuth.Client;
import com.pairup.reference.PairUpAuth.InMemoryTokenStore;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.RawStomp;
import com.pairup.support.TokenForge;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Kiểm chứng lớp gọi API mẫu cho Android (ApiModels, PairUpApi, PairUpAuth) chạy với server THẬT qua Retrofit và OkHttp: các lớp dữ liệu
 * khớp JSON của server, token tự gắn và tự làm mới đúng một lần, lỗi đọc đúng. Nếu test này đỏ thì đoạn mã mẫu trong
 * docs/android-guide.md không còn đúng và phải sửa.
 */
class ReferenceApiTest extends ChatTestBase {

    @Value("${pairup.jwt.secret}") String secret;

    private String baseUrl() {
        return "http://127.0.0.1:" + port() + "/";
    }

    /** Một "máy" Android: kho token riêng, cờ báo phiên đã hết. */
    private final class Phone {
        final InMemoryTokenStore store = new InMemoryTokenStore();
        final AtomicBoolean sessionExpired = new AtomicBoolean();
        final Client client = PairUpAuth.create(baseUrl(), store, () -> sessionExpired.set(true));

        /** Đăng nhập bằng Retrofit và lưu token như app thật. */
        AuthResponse login(Account acc, String device) throws IOException {
            retrofit2.Response<AuthResponse> r = client.api.login(new LoginRequest(acc.email(), acc.password(), device)).execute();
            assertThat(r.isSuccessful()).as("đăng nhập: %s", r.code()).isTrue();
            client.session.onLoggedIn(r.body());
            return r.body();
        }

        /** Giả lập access token đã hết hạn (đã qua 15 phút) mà refresh token vẫn còn tốt. */
        void expireAccessToken(Account acc) {
            store.save(TokenForge.forge(userId(acc.email()), secret, Instant.now().minusSeconds(120)), store.refreshToken());
        }
    }

    private int refreshRowCount(java.util.UUID family) {
        return jdbc.queryForObject("select count(*) from refresh_token where family_id = ?", Integer.class, family);
    }

    // ------------------------------------------------------------------ đăng ký, đăng nhập, lỗi

    @Test
    @DisplayName("Đăng ký, nhập mã email, nhận token và hồ sơ: đúng thứ tự gọi, các lớp dữ liệu đọc đúng JSON")
    void onboardingFlow() throws Exception {
        Phone phone = new Phone();
        String email = newEmail();
        RegisterRequest request = new RegisterRequest(email, PASSWORD, "Nguyễn An", "B1");
        request.goals = Arrays.asList("TRAVEL", "WORK");
        request.dailyGoalMinutes = 15;

        var registered = phone.client.api.register(request).execute();
        assertThat(registered.code()).isEqualTo(201);
        assertThat(registered.body().verificationRequired).isTrue();
        assertThat(registered.body().codeExpiresInSeconds).isEqualTo(600);
        assertThat(registered.body().resendAfterSeconds).isEqualTo(60);

        var verified = phone.client.api.verifyEmail(new VerifyEmailRequest(email, awaitCode(email), "Pixel 8")).execute();
        assertThat(verified.code()).isEqualTo(200);
        phone.client.session.onLoggedIn(verified.body());
        assertThat(verified.body().expiresIn).isEqualTo(900);

        User me = phone.client.api.me().execute().body();
        assertThat(me.email).isEqualTo(email);
        assertThat(me.displayName).isEqualTo("Nguyễn An");
        assertThat(me.level).isEqualTo("B1");
        assertThat(me.goals).containsExactly("TRAVEL", "WORK");
        assertThat(me.dailyGoalMinutes).isEqualTo(15);
        assertThat(me.avatarUrl).isNull();
    }

    @Test
    @DisplayName("Đọc lỗi chuẩn: sai mật khẩu, dữ liệu sai (có details), chưa xác nhận email, chưa đăng nhập (không có nội dung)")
    void errorParsing() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        String pending = newEmail();
        register(pending, PASSWORD);

        var wrongPassword = phone.client.api.login(new LoginRequest(acc.email(), "Sai12345", "D")).execute();
        ApiError e1 = PairUpAuth.parseError(wrongPassword);
        assertThat(wrongPassword.code()).isEqualTo(401);
        assertThat(e1.code).isEqualTo("INVALID_CREDENTIALS");
        assertThat(e1.message).isNotBlank();

        var weak = phone.client.api.register(new RegisterRequest(newEmail(), "abc", "X", "B1")).execute();
        ApiError e2 = PairUpAuth.parseError(weak);
        assertThat(e2.code).isEqualTo("VALIDATION_ERROR");
        assertThat(e2.details).containsKey("password");

        ApiError e3 = PairUpAuth.parseError(phone.client.api.login(new LoginRequest(pending, PASSWORD, "D")).execute());
        assertThat(e3.code).isEqualTo("EMAIL_NOT_VERIFIED");

        var noToken = phone.client.api.me().execute();
        assertThat(noToken.code()).isEqualTo(401);
        assertThat(PairUpAuth.parseError(noToken).code).isEqualTo("HTTP_401");
        assertThat(phone.sessionExpired.get()).as("401 do chưa đăng nhập hoặc sai mật khẩu không được coi là hết phiên").isFalse() ;
    }

    @Test
    @DisplayName("401 của chính API đăng nhập (sai mật khẩu) KHÔNG kích hoạt làm mới token")
    void loginFailureDoesNotTriggerRefresh() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        int tokensBefore = jdbc.queryForObject("select count(*) from refresh_token", Integer.class);
        phone.store.save("token-bat-ky", "refresh-bat-ky");

        var r = phone.client.api.login(new LoginRequest(acc.email(), "Sai12345", "D")).execute();

        assertThat(r.code()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select count(*) from refresh_token", Integer.class)).isEqualTo(tokensBefore);
        assertThat(phone.sessionExpired.get()).isFalse();
        assertThat(phone.store.refreshToken()).as("không bị xóa nhầm").isEqualTo("refresh-bat-ky");
    }

    @Test
    @DisplayName("Quên mật khẩu 3 bước bằng Retrofit, rồi đăng nhập bằng mật khẩu mới")
    void forgotPasswordFlow() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        int before = mail.count(acc.email());

        assertThat(phone.client.api.forgotPassword(new EmailRequest(acc.email())).execute().code()).isEqualTo(204);
        String code = awaitCode(acc.email(), before);
        var reset = phone.client.api.verifyResetCode(new VerifyResetCodeRequest(acc.email(), code)).execute();
        assertThat(reset.body().resetToken).isNotBlank();
        assertThat(reset.body().expiresInSeconds).isEqualTo(600);
        assertThat(phone.client.api.resetPassword(new ResetPasswordRequest(reset.body().resetToken, NEW_PASSWORD)).execute().code())
                .isEqualTo(204);

        var login = phone.client.api.login(new LoginRequest(acc.email(), NEW_PASSWORD, "D")).execute();
        assertThat(login.code()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ làm mới token

    @Test
    @DisplayName("Access token hết hạn: yêu cầu tự được làm mới và gửi lại, app không thấy lỗi; CẢ HAI token trong kho được thay")
    void expiredTokenIsRefreshedTransparently() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");
        String oldRefresh = phone.store.refreshToken();
        phone.expireAccessToken(acc);
        String expired = phone.store.accessToken();

        var r = phone.client.api.me().execute();

        assertThat(r.code()).isEqualTo(200);
        assertThat(r.body().email).isEqualTo(acc.email());
        assertThat(phone.store.accessToken()).isNotEqualTo(expired);
        assertThat(phone.store.refreshToken()).as("refresh token cũ chỉ dùng một lần nên phải được thay").isNotEqualTo(oldRefresh);
        assertThat(phone.sessionExpired.get()).isFalse();
    }

    @Test
    @DisplayName("8 yêu cầu CÙNG LÚC gặp token hết hạn: chỉ làm mới MỘT lần (không bị coi là dùng lại token và đăng xuất), cả 8 đều thành công")
    void concurrentRequestsRefreshOnlyOnce() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        AuthResponse first = phone.login(acc, "Pixel 8");
        java.util.UUID family = jwtService.parse(first.accessToken).orElseThrow().familyId();
        phone.expireAccessToken(acc);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Integer>> jobs = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                jobs.add(() -> phone.client.api.me().execute().code());
            }
            List<Integer> codes = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(jobs)) {
                codes.add(f.get());
            }
            assertThat(codes).as("mã trạng thái: %s", codes).containsOnly(200);
        } finally {
            pool.shutdownNow();
        }

        assertThat(refreshRowCount(family)).as("1 token lúc đăng nhập + đúng 1 token do làm mới").isEqualTo(2);
        assertThat(phone.sessionExpired.get()).isFalse();
    }

    @Test
    @DisplayName("Refresh token cũng bị thu hồi (đã đăng xuất mọi thiết bị ở máy khác): yêu cầu trả 401, kho token bị xóa, onSessionExpired được gọi")
    void sessionExpiresWhenRefreshTokenRevoked() throws Exception {
        Phone phone = new Phone();
        Phone other = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");
        other.login(acc, "Laptop");
        assertThat(other.client.api.logoutAll().execute().code()).isEqualTo(204);

        var r = phone.client.api.me().execute();

        assertThat(r.code()).isEqualTo(401);
        assertThat(phone.sessionExpired.get()).isTrue();
        assertThat(phone.store.accessToken()).isNull();
        assertThat(phone.store.refreshToken()).isNull();
    }

    @Test
    @DisplayName("Làm mới token gặp lỗi tạm thời (server 503): yêu cầu thất bại bằng IOException nhưng KHÔNG bị đăng xuất, token giữ nguyên")
    void transientRefreshFailureKeepsSession() throws Exception {
        var acc = newVerifiedAccount();
        InMemoryTokenStore store = new InMemoryTokenStore();
        AtomicBoolean expired = new AtomicBoolean();
        // "Mạng" chỉ làm hỏng API làm mới (trả 503), các API khác đi bình thường
        OkHttpClient failingRefresh = new OkHttpClient.Builder().addInterceptor(chain -> {
            if (chain.request().url().encodedPath().endsWith("/api/auth/refresh")) {
                return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503).message("Unavailable")
                        .body(ResponseBody.create("", MediaType.parse("application/json"))).build();
            }
            return chain.proceed(chain.request());
        }).build();
        PairUpApi bare = new Retrofit.Builder().baseUrl(baseUrl()).client(failingRefresh)
                .addConverterFactory(GsonConverterFactory.create()).build().create(PairUpApi.class);
        PairUpAuth.SessionManager session = new PairUpAuth.SessionManager(bare, store, () -> expired.set(true));
        OkHttpClient http = new OkHttpClient.Builder().addInterceptor(new PairUpAuth.AuthInterceptor(store))
                .authenticator(new PairUpAuth.TokenAuthenticator(session)).build();
        PairUpApi api = new Retrofit.Builder().baseUrl(baseUrl()).client(http)
                .addConverterFactory(GsonConverterFactory.create()).build().create(PairUpApi.class);
        store.save(TokenForge.forge(userId(acc.email()), secret, Instant.now().minusSeconds(60)), "refresh-con-tot");

        assertThatThrownBy(() -> api.me().execute()).isInstanceOf(IOException.class);

        assertThat(expired.get()).isFalse();
        assertThat(store.refreshToken()).isEqualTo("refresh-con-tot");
    }

    @Test
    @DisplayName("SessionManager.accessToken(): token còn hạn trả nguyên (không làm mới); sắp hết hạn (dưới 30 giây) thì làm mới trước")
    void proactiveRefresh() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        AuthResponse login = phone.login(acc, "Pixel 8");

        assertThat(phone.client.session.accessToken(false)).as("còn hạn thì giữ nguyên").isEqualTo(login.accessToken);

        String almostExpired = TokenForge.forge(userId(acc.email()), secret, Instant.now().plusSeconds(10));
        phone.store.save(almostExpired, phone.store.refreshToken());
        String renewed = phone.client.session.accessToken(false);
        assertThat(renewed).isNotEqualTo(almostExpired);
        assertThat(me(renewed).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("SessionManager làm TokenProvider cho PairUpStompClient: WebSocket tự làm mới token hết hạn rồi nối được")
    void sessionManagerFeedsTheWebSocketClient() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");
        phone.expireAccessToken(acc);
        java.util.concurrent.CountDownLatch connected = new java.util.concurrent.CountDownLatch(1);
        PairUpStompClient ws = new PairUpStompClient("ws://127.0.0.1:" + port() + "/ws", phone.client.http, phone.client.session,
                new PairUpStompClient.Listener() {
                    @Override
                    public void onConnected() {
                        connected.countDown();
                    }
                }, 100, 1_000);
        try {
            ws.start();

            assertThat(connected.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } finally {
            ws.stop();
        }
    }

    // ------------------------------------------------------------------ hồ sơ, cài đặt, thiết bị, ảnh

    @Test
    @DisplayName("Sửa hồ sơ từng phần: chỉ trường được gán mới được gửi, các trường khác giữ nguyên")
    void partialProfileUpdate() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");

        UpdateProfileRequest nameOnly = new UpdateProfileRequest();
        nameOnly.displayName = "Tên Mới";
        User afterName = phone.client.api.updateProfile(nameOnly).execute().body();
        assertThat(afterName.displayName).isEqualTo("Tên Mới");
        assertThat(afterName.goals).containsExactly("TRAVEL");
        assertThat(afterName.dailyGoalMinutes).isEqualTo(10);

        UpdateProfileRequest goalsOnly = new UpdateProfileRequest();
        goalsOnly.goals = Arrays.asList("WORK", "FUN");
        goalsOnly.dailyGoalMinutes = 30;
        User afterGoals = phone.client.api.updateProfile(goalsOnly).execute().body();
        assertThat(afterGoals.displayName).isEqualTo("Tên Mới");
        assertThat(afterGoals.goals).containsExactly("WORK", "FUN");
        assertThat(afterGoals.dailyGoalMinutes).isEqualTo(30);

        UpdateProfileRequest bad = new UpdateProfileRequest();
        bad.dailyGoalMinutes = 7;
        assertThat(PairUpAuth.parseError(phone.client.api.updateProfile(bad).execute()).code).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("Cài đặt: lấy mặc định, sửa từng phần, giờ nhắc đổi dạng HH:mm thành HH:mm:ss, tốc độ AI đọc đúng kiểu số")
    void settingsRoundTrip() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");

        Settings defaults = phone.client.api.settings().execute().body();
        assertThat(defaults.reminderEnabled).isFalse();
        assertThat(defaults.reminderDays).isEqualTo(127);
        assertThat(defaults.aiSpeed).isEqualTo(1.0);
        assertThat(defaults.reminderTime).isNull();

        UpdateSettingsRequest update = new UpdateSettingsRequest();
        update.reminderEnabled = true;
        update.reminderTime = "20:00";
        update.reminderDays = 31;
        update.aiSpeed = 0.75;
        Settings saved = phone.client.api.updateSettings(update).execute().body();
        assertThat(saved.reminderEnabled).isTrue();
        assertThat(saved.reminderTime).isEqualTo("20:00:00");
        assertThat(saved.reminderDays).isEqualTo(31);
        assertThat(saved.aiSpeed).isEqualTo(0.75);
        assertThat(saved.showOnline).as("trường không gửi giữ nguyên").isTrue();
    }

    @Test
    @DisplayName("Đổi mật khẩu: nhận token MỚI, token cũ chết ngay; app lưu token mới thì gọi tiếp bình thường")
    void changePasswordReplacesTokens() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        AuthResponse old = phone.login(acc, "Pixel 8");

        var r = phone.client.api.changePassword(new ChangePasswordRequest(PASSWORD, NEW_PASSWORD, "Pixel 8")).execute();
        assertThat(r.code()).isEqualTo(200);
        assertThat(me(old.accessToken).status()).as("token cũ chết ngay").isEqualTo(401);

        phone.client.session.onLoggedIn(r.body());
        assertThat(phone.client.api.me().execute().code()).isEqualTo(200);
    }

    @Test
    @DisplayName("Thiết bị đăng nhập: danh sách có cờ current đúng; đăng xuất thiết bị khác từ danh sách; đăng xuất thiết bị này trả 204")
    void sessionsAndLogout() throws Exception {
        Phone phone = new Phone();
        Phone tablet = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");
        tablet.login(acc, "Tablet");

        List<Session> list = phone.client.api.sessions().execute().body();
        Session current = list.stream().filter(s -> s.current).findFirst().orElseThrow();
        assertThat(current.deviceName).isEqualTo("Pixel 8");
        Session other = list.stream().filter(s -> "Tablet".equals(s.deviceName)).findFirst().orElseThrow();

        assertThat(phone.client.api.revokeSession(other.familyId).execute().code()).isEqualTo(204);
        assertThat(tablet.client.api.me().execute().code()).as("máy bảng đã bị đăng xuất từ xa").isEqualTo(401);

        assertThat(phone.client.api.logout().execute().code()).isEqualTo(204);
        phone.client.session.onLoggedOut();
        assertThat(phone.store.accessToken()).isNull();
    }

    @Test
    @DisplayName("Tải ảnh đại diện bằng multipart (phần tên 'file'), rồi xóa")
    void avatarUploadAndDelete() throws Exception {
        Phone phone = new Phone();
        var acc = newVerifiedAccount();
        phone.login(acc, "Pixel 8");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB), "jpg", out);
        MultipartBody.Part part = MultipartBody.Part.createFormData("file", "avatar.jpg",
                RequestBody.create(out.toByteArray(), MediaType.parse("image/jpeg")));

        User uploaded = phone.client.api.uploadAvatar(part).execute().body();

        assertThat(uploaded.avatarUrl).startsWith("https://");
        assertThat(phone.client.api.deleteAvatar().execute().code()).isEqualTo(204);
        assertThat(phone.client.api.me().execute().body().avatarUrl).isNull();
    }

    @Test
    @DisplayName("Đăng xuất mọi thiết bị KHÁC qua Retrofit (logoutOthers): máy gọi ở lại, máy kia bị đá về màn Đăng nhập")
    void logoutOthers() throws Exception {
        Phone mine = new Phone();
        Phone other = new Phone();
        var acc = newVerifiedAccount();
        mine.login(acc, "Pixel 8");
        other.login(acc, "Tablet");

        assertThat(mine.client.api.logoutOthers().execute().code()).isEqualTo(204);

        assertThat(mine.client.api.me().execute().code()).isEqualTo(200);
        assertThat(mine.sessionExpired.get()).isFalse();
        assertThat(other.client.api.me().execute().code()).isEqualTo(401);
        assertThat(other.sessionExpired.get()).as("máy bị đá phải được đưa về màn Đăng nhập").isTrue();
        var sessions = mine.client.api.sessions().execute().body();
        assertThat(sessions).hasSize(1);
        assertThat(sessions.get(0).current).isTrue();
    }

    // ------------------------------------------------------------------ kết bạn

    @Test
    @DisplayName("Kết bạn qua Retrofit: gửi lời mời, người kia thấy REQUEST_RECEIVED và nhận sự kiện FRIEND_REQUEST, chấp nhận, hủy bạn; lỗi đọc đúng mã")
    void friends() throws Exception {
        Phone pa = new Phone();
        Phone pb = new Phone();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        pa.login(a, "Pixel 8");
        pb.login(b, "Tablet");
        long conv = openConv(a, b);
        long uidB = userId(b.email());
        long countBefore = subscriptionCount(uidB, "/user/queue/friend");
        try (RawStomp wsB = wsConnect(b.accessToken())) {
            wsB.subscribe("f", "/user/queue/friend");
            awaitSubscribed(uidB, "/user/queue/friend", (int) countBefore + 1);

            assertThat(PairUpAuth.parseError(pb.client.api.acceptFriend(conv).execute()).code).isEqualTo("NO_PENDING_REQUEST");
            Conversation sent = pa.client.api.friendRequest(conv).execute().body();
            assertThat(sent.friendStatus).isEqualTo("REQUEST_SENT");
            assertThat(pb.client.api.conversations().execute().body().get(0).friendStatus).isEqualTo("REQUEST_RECEIVED");

            var frame = wsB.awaitFrame("MESSAGE", WAIT);
            assertThat(frame).isNotNull();
            ApiModels.FriendEvent event = new com.google.gson.Gson().fromJson(frame.body(), ApiModels.FriendEvent.class);
            assertThat(event.type).isEqualTo("FRIEND_REQUEST");
            assertThat(event.conversationId).isEqualTo(conv);
            assertThat(event.user.id).isEqualTo(userId(a.email()));
            assertThat(event.user.displayName).isNotBlank();
        }

        assertThat(pb.client.api.acceptFriend(conv).execute().body().friendStatus).isEqualTo("FRIENDS");
        assertThat(pa.client.api.conversations().execute().body().get(0).friendStatus).isEqualTo("FRIENDS");
        assertThat(pa.client.api.unfriend(conv).execute().body().friendStatus).isEqualTo("NONE");
        assertThat(pb.client.api.friendRequest(conv).execute().body().friendStatus).isEqualTo("REQUEST_SENT");
        assertThat(pa.client.api.declineFriend(conv).execute().body().friendStatus).isEqualTo("NONE");
        assertThat(pa.client.api.block(conv).execute().code()).isEqualTo(204);
        assertThat(PairUpAuth.parseError(pb.client.api.friendRequest(conv).execute()).code).isEqualTo("BLOCKED");
    }

    // ------------------------------------------------------------------ gọi video và thông báo

    @Test
    @DisplayName("Gọi video qua Retrofit: bấm gọi, người kia nhận sự kiện INVITE, nhận cuộc gọi có token vào phòng, người gọi nhận ACCEPTED kèm token, kết thúc ghi phút; lỗi đọc đúng mã")
    void videoCall() throws Exception {
        Phone pa = new Phone();
        Phone pb = new Phone();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        pa.login(a, "Pixel 8");
        pb.login(b, "Tablet");
        long conv = openConv(a, b);
        assertThat(PairUpAuth.parseError(pa.client.api.startCall(conv).execute()).code).isEqualTo("NOT_FRIENDS");
        pa.client.api.friendRequest(conv).execute();
        pb.client.api.acceptFriend(conv).execute();
        assertThat(pb.client.api.registerPushToken(new ApiModels.RegisterTokenRequest("fcm-b")).execute().code()).isEqualTo(204);

        long uidA = userId(a.email());
        long uidB = userId(b.email());
        long beforeA = subscriptionCount(uidA, "/user/queue/call");
        long beforeB = subscriptionCount(uidB, "/user/queue/call");
        try (RawStomp wsA = wsConnect(a.accessToken()); RawStomp wsB = wsConnect(b.accessToken())) {
            wsA.subscribe("ca", "/user/queue/call");
            wsB.subscribe("cb", "/user/queue/call");
            awaitSubscribed(uidA, "/user/queue/call", (int) beforeA + 1);
            awaitSubscribed(uidB, "/user/queue/call", (int) beforeB + 1);

            var started = pa.client.api.startCall(conv).execute();
            assertThat(started.code()).isEqualTo(201);
            ApiModels.CallInfo call = started.body();
            assertThat(call.status).isEqualTo("RINGING");
            assertThat(call.role).isEqualTo("CALLER");
            assertThat(call.agora).isNull();

            ApiModels.CallEvent invite = new com.google.gson.Gson().fromJson(wsB.awaitFrame("MESSAGE", WAIT).body(), ApiModels.CallEvent.class);
            assertThat(invite.type).isEqualTo("INVITE");
            assertThat(invite.callId).isEqualTo(call.callId);
            assertThat(invite.peer.id).isEqualTo(uidA);
            assertThat(invite.expiresAt).isEqualTo(call.expiresAt);

            ApiModels.CallInfo accepted = pb.client.api.acceptCall(call.callId).execute().body();
            assertThat(accepted.status).isEqualTo("ACCEPTED");
            assertThat(accepted.agora.uid).isEqualTo((int) uidB);
            assertThat(accepted.agora.token).isNotBlank();

            ApiModels.CallEvent acceptedEvent = new com.google.gson.Gson().fromJson(wsA.awaitFrame("MESSAGE", WAIT).body(), ApiModels.CallEvent.class);
            assertThat(acceptedEvent.type).isEqualTo("ACCEPTED");
            assertThat(acceptedEvent.agora.channel).isEqualTo(accepted.agora.channel);
            assertThat(acceptedEvent.agora.uid).isEqualTo((int) uidA);
            assertThat(pa.client.api.callInfo(call.callId).execute().body().agora.token).isNotBlank();

            assertThat(PairUpAuth.parseError(pa.client.api.startCall(conv).execute()).code).isEqualTo("ALREADY_IN_CALL");
            ApiModels.CallInfo ended = pa.client.api.endCall(call.callId).execute().body();
            assertThat(ended.status).isEqualTo("ENDED");
            assertThat(ended.durationSeconds).isNotNull();
            assertThat(pb.client.api.callInfo(call.callId).execute().body().status).isEqualTo("ENDED");
        }
        assertThat(pb.client.api.unregisterPushToken(new ApiModels.RegisterTokenRequest("fcm-b")).execute().code()).isEqualTo(204);
        assertThat(PairUpAuth.parseError(pb.client.api.acceptCall(java.util.UUID.randomUUID().toString()).execute()).code).isEqualTo("CALL_NOT_FOUND");
    }

    @Test
    @DisplayName("Luyện với người qua Retrofit: bộ lọc và chủ đề, tìm bạn luyện, nhận MATCH_FOUND kèm token riêng, kết thúc nhận conversationId, lỗi đọc đúng mã")
    void randomMatch() throws Exception {
        Phone pa = new Phone();
        Phone pb = new Phone();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        pa.login(a, "Pixel 8");
        pb.login(b, "Tablet");

        assertThat(pa.client.api.topics().execute().body()).hasSize(10);
        ApiModels.UpdateMatchPreferencesRequest up = new ApiModels.UpdateMatchPreferencesRequest();
        up.topics = java.util.List.of("TRAVEL");
        ApiModels.MatchPreferences prefs = pa.client.api.updateMatchPreferences(up).execute().body();
        assertThat(prefs.matchSame).isTrue();
        assertThat(prefs.topics).containsExactly("TRAVEL");
        up.topics = null;
        up.matchSame = false;
        assertThat(PairUpAuth.parseError(pa.client.api.updateMatchPreferences(up).execute()).code).isEqualTo("VALIDATION_ERROR");
        assertThat(pa.client.api.matchPreferences().execute().body().matchSame).isTrue();

        long uidA = userId(a.email());
        long uidB = userId(b.email());
        long beforeA = subscriptionCount(uidA, "/user/queue/match");
        long beforeB = subscriptionCount(uidB, "/user/queue/session");
        try (RawStomp wsA = wsConnect(a.accessToken()); RawStomp wsB = wsConnect(b.accessToken())) {
            wsA.subscribe("ma", "/user/queue/match");
            wsB.subscribe("sb", "/user/queue/session");
            awaitSubscribed(uidA, "/user/queue/match", (int) beforeA + 1);
            awaitSubscribed(uidB, "/user/queue/session", (int) beforeB + 1);

            ApiModels.MatchState waiting = pa.client.api.matchJoin().execute().body();
            assertThat(waiting.status).isEqualTo("WAITING");
            assertThat(waiting.waitingSince).isNotNull();
            ApiModels.MatchState matched = pb.client.api.matchJoin().execute().body();
            assertThat(matched.status).isEqualTo("MATCHED");
            assertThat(matched.session.peer.id).isEqualTo(uidA);
            assertThat(matched.session.agora.uid).isEqualTo((int) uidB);
            assertThat(matched.session.agora.token).isNotBlank();

            ApiModels.MatchEvent found = new com.google.gson.Gson().fromJson(wsA.awaitFrame("MESSAGE", WAIT).body(), ApiModels.MatchEvent.class);
            assertThat(found.type).isEqualTo("MATCH_FOUND");
            assertThat(found.session.sessionId).isEqualTo(matched.session.sessionId);
            assertThat(found.session.agora.channel).isEqualTo(matched.session.agora.channel);
            assertThat(found.session.agora.uid).isEqualTo((int) uidA);

            // mic/camera: người kia nhận PEER_MEDIA, mở lại app đọc được ở /current
            assertThat(pa.client.api.matchMediaStatus(matched.session.sessionId, new ApiModels.MediaStatusRequest(false, null)).execute().code()).isEqualTo(204);
            ApiModels.SessionEvent media = new com.google.gson.Gson().fromJson(wsB.awaitFrame("MESSAGE", WAIT).body(), ApiModels.SessionEvent.class);
            assertThat(media.type).isEqualTo("PEER_MEDIA");
            assertThat(media.mic).isFalse();
            assertThat(media.camera).isNull();
            assertThat(pb.client.api.matchCurrent().execute().body().session.peerMic).isFalse();
            assertThat(PairUpAuth.parseError(pa.client.api.matchRate(matched.session.sessionId, new ApiModels.RatingRequest(1)).execute()).code).isEqualTo("SESSION_NOT_ENDED");

            assertThat(PairUpAuth.parseError(pa.client.api.matchEnd(java.util.UUID.randomUUID().toString()).execute()).code).isEqualTo("SESSION_NOT_FOUND");
            ApiModels.SessionSummary summary = pa.client.api.matchEnd(matched.session.sessionId).execute().body();
            assertThat(summary.reason).isEqualTo("END");
            assertThat(summary.conversationId).isPositive();

            ApiModels.SessionEvent ended = new com.google.gson.Gson().fromJson(wsB.awaitFrame("MESSAGE", WAIT).body(), ApiModels.SessionEvent.class);
            assertThat(ended.type).isEqualTo("SESSION_ENDED");
            assertThat(ended.byPeer).isTrue();
            assertThat(ended.conversationId).isEqualTo(summary.conversationId);
            // sau buổi: đánh giá và báo cáo
            assertThat(pa.client.api.matchRate(matched.session.sessionId, new ApiModels.RatingRequest(-1)).execute().code()).isEqualTo(204);
            ApiModels.ReportRequest rr = new ApiModels.ReportRequest();
            rr.sessionId = matched.session.sessionId;
            rr.reason = "HARASSMENT";
            rr.description = "nói chuyện không lịch sự";
            var reported = pa.client.api.report(rr).execute();
            assertThat(reported.code()).isEqualTo(201);
            assertThat(reported.body().status).isEqualTo("PENDING");
            assertThat(PairUpAuth.parseError(pa.client.api.report(rr).execute()).code).isEqualTo("ALREADY_REPORTED");
            // "Lưu bạn luyện": dùng lại API kết bạn với conversationId của buổi
            assertThat(pa.client.api.friendRequest(summary.conversationId).execute().code()).isEqualTo(200);
        }
        assertThat(pa.client.api.matchCurrent().execute().body().status).isEqualTo("IDLE");
        assertThat(pa.client.api.matchLeave().execute().body().status).isEqualTo("IDLE");
    }

    @Test
    @DisplayName("Thông báo qua Retrofit: cuộc gọi lỡ và lời mời kết bạn hiện trong danh sách, bộ lọc chưa đọc, đánh dấu đã đọc, phân trang, đánh dấu tất cả")
    void notificationsList() throws Exception {
        Phone pa = new Phone();
        Phone pb = new Phone();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        pa.login(a, "Pixel 8");
        pb.login(b, "Tablet");
        long conv = openConv(a, b);
        pa.client.api.friendRequest(conv).execute();
        pb.client.api.acceptFriend(conv).execute();
        ApiModels.CallInfo call = pa.client.api.startCall(conv).execute().body();
        pa.client.api.endCall(call.callId).execute();                       // người gọi hủy: b có cuộc gọi lỡ

        ApiModels.NotificationPage all = pb.client.api.notifications(false, null, null).execute().body();
        assertThat(all.items).extracting(n -> n.type).containsExactly("MISSED_CALL", "FRIEND_ACCEPTED", "FRIEND_REQUEST");
        assertThat(all.unreadCount).isEqualTo(3);
        assertThat(all.items.get(0).actor.id).isEqualTo(userId(a.email()));
        assertThat(all.items.get(0).conversationId).isEqualTo(conv);
        assertThat(all.items.get(2).resolved).isTrue();

        assertThat(pb.client.api.markNotificationRead(all.items.get(0).id).execute().code()).isEqualTo(204);
        ApiModels.NotificationPage unread = pb.client.api.notifications(true, null, null).execute().body();
        assertThat(unread.items).hasSize(2);
        assertThat(unread.unreadCount).isEqualTo(2);

        ApiModels.NotificationPage first = pb.client.api.notifications(false, null, 2).execute().body();
        assertThat(first.items).hasSize(2);
        assertThat(first.hasMore).isTrue();
        ApiModels.NotificationPage rest = pb.client.api.notifications(false, first.items.get(1).id, 2).execute().body();
        assertThat(rest.items).hasSize(1);
        assertThat(rest.hasMore).isFalse();

        assertThat(pb.client.api.markAllNotificationsRead().execute().code()).isEqualTo(204);
        assertThat(pb.client.api.notifications(true, null, null).execute().body().items).isEmpty();
        assertThat(PairUpAuth.parseError(pb.client.api.markNotificationRead(999999).execute()).code).isEqualTo("NOT_FOUND");
    }

    // ------------------------------------------------------------------ mục tiêu hôm nay

    @Test
    @DisplayName("Mục tiêu hôm nay qua Retrofit: Chưa đạt, Đang đạt (AI có chủ đề, người có tên), Đã đạt kèm chuỗi; đổi mục tiêu không đổi hôm nay; xóa sạch")
    void goalToday() throws Exception {
        Phone phone = new Phone();
        var a = newVerifiedAccount();
        var linh = newVerifiedAccount();
        phone.login(a, "Pixel 8");

        GoalToday start = phone.client.api.goalToday().execute().body();
        assertThat(start.state).isEqualTo("NOT_STARTED");
        assertThat(start.goalMinutes).isEqualTo(10);
        assertThat(start.doneSeconds).isZero();
        assertThat(start.streak.current).isZero();
        assertThat(start.sessions).isEmpty();

        phone.client.api.devPractice(new DevPracticeRequest("AI", "Gọi món ở nhà hàng", null, 240, null)).execute();
        var second = phone.client.api.devPractice(new DevPracticeRequest("HUMAN", null, userId(linh.email()), 180, null)).execute().body();
        assertThat(second.counted).isTrue();
        GoalToday mid = phone.client.api.goalToday().execute().body();
        assertThat(mid.state).isEqualTo("IN_PROGRESS");
        assertThat(mid.doneSeconds).isEqualTo(420);
        assertThat(mid.sessions).hasSize(2);
        assertThat(mid.sessions.get(0).kind).isEqualTo("HUMAN");
        assertThat(mid.sessions.get(0).peer.id).isEqualTo(userId(linh.email()));
        assertThat(mid.sessions.get(0).topic).isNull();
        assertThat(mid.sessions.get(1).kind).isEqualTo("AI");
        assertThat(mid.sessions.get(1).topic).isEqualTo("Gọi món ở nhà hàng");
        assertThat(mid.sessions.get(1).peer).isNull();

        assertThat(phone.client.api.devPractice(new DevPracticeRequest("AI", "Chu de", null, 29, null)).execute().body().counted).isFalse();
        phone.client.api.devPractice(new DevPracticeRequest("AI", "Chu de", null, 180, null)).execute();
        GoalToday done = phone.client.api.goalToday().execute().body();
        assertThat(done.state).isEqualTo("ACHIEVED");
        assertThat(done.streak.current).isEqualTo(1);
        assertThat(done.streak.best).isEqualTo(1);

        UpdateProfileRequest change = new UpdateProfileRequest();
        change.dailyGoalMinutes = 30;
        assertThat(phone.client.api.updateProfile(change).execute().body().dailyGoalMinutes).isEqualTo(30);
        assertThat(phone.client.api.goalToday().execute().body().goalMinutes).as("hôm nay giữ mục tiêu cũ").isEqualTo(10);

        assertThat(phone.client.api.devPracticeReset().execute().code()).isEqualTo(204);
        assertThat(phone.client.api.goalToday().execute().body().state).isEqualTo("NOT_STARTED");
        assertThat(PairUpAuth.parseError(phone.client.api.devPractice(new DevPracticeRequest("AI", null, null, 60, null)).execute()).code)
                .isEqualTo("VALIDATION_ERROR");
    }

    // ------------------------------------------------------------------ tin nhắn

    @Test
    @DisplayName("Chat qua Retrofit: mở cuộc trò chuyện, danh sách, lịch sử (before/after), đã đọc, chặn và bỏ chặn; tin do người kia gửi qua WebSocket")
    void chatApis() throws Exception {
        Phone phone = new Phone();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        phone.login(a, "Pixel 8");
        DmSocket sockB = dmSocket(b);

        long conv = openConv(a, b);                      // cuộc trò chuyện thật sinh ra khi ghép cặp; test dựng thẳng bằng SQL
        var listed = phone.client.api.conversations().execute();
        assertThat(listed.code()).isEqualTo(200);
        var opened = listed.body().get(0);
        assertThat(opened.id).isEqualTo(conv);
        assertThat(opened.peer.id).isEqualTo(userId(b.email()));
        assertThat(opened.friendStatus).isEqualTo("NONE");
        assertThat(opened.blockStatus).isEqualTo("NONE");
        assertThat(opened.lastMessage).isNull();

        for (int i = 1; i <= 3; i++) {
            sockB.send(conv, "b-" + i, "tin " + i);
            sockB.awaitEvent("ACK", WAIT);
        }

        List<Conversation> list = phone.client.api.conversations().execute().body();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).unreadCount).isEqualTo(3);
        assertThat(list.get(0).lastMessage.content).isEqualTo("tin 3");

        MessagePage newest = phone.client.api.messages(conv, null, null, 2).execute().body();
        assertThat(newest.messages).extracting(m -> m.content).containsExactly("tin 3", "tin 2");
        assertThat(newest.hasMore).isTrue();
        MessagePage older = phone.client.api.messages(conv, newest.messages.get(1).id, null, null).execute().body();
        assertThat(older.messages).extracting(m -> m.content).containsExactly("tin 1");
        MessagePage catchUp = phone.client.api.messages(conv, null, older.messages.get(0).id, null).execute().body();
        assertThat(catchUp.messages).extracting(m -> m.content).containsExactly("tin 2", "tin 3");

        var read = phone.client.api.markRead(conv, new MarkReadRequest(newest.messages.get(0).id)).execute();
        assertThat(read.body().readCount).isEqualTo(3);
        assertThat(phone.client.api.conversations().execute().body().get(0).unreadCount).isZero();

        assertThat(phone.client.api.block(conv).execute().code()).isEqualTo(204);
        assertThat(phone.client.api.conversations().execute().body().get(0).blockStatus).isEqualTo("BLOCKED_BY_ME");
        assertThat(phone.client.api.unblock(conv).execute().code()).isEqualTo(204);
        assertThat(phone.client.api.conversations().execute().body().get(0).blockStatus).isEqualTo("NONE");

        var outsider = phone.client.api.messages(999_999L, null, null, null).execute();
        assertThat(outsider.code()).isEqualTo(404);
        assertThat(PairUpAuth.parseError(outsider).code).isEqualTo("NOT_FOUND");
        assertThat(Duration.ofSeconds(1)).isPositive();
    }
}
