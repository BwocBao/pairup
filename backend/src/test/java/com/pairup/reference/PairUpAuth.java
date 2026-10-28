package com.pairup.reference;

import com.google.gson.Gson;
import com.pairup.reference.ApiModels.ApiError;
import com.pairup.reference.ApiModels.AuthResponse;
import com.pairup.reference.ApiModels.RefreshRequest;
import com.pairup.reference.PairUpStompClient.AuthLostException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.Authenticator;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * XÁC THỰC CHO APP ANDROID: giữ token, tự gắn vào mọi yêu cầu, tự làm mới khi hết hạn, và chỉ làm mới MỘT lần dù nhiều yêu cầu cùng
 * gặp 401. Bản mẫu để COPY vào dự án Android (đổi tên gói); có test với server thật ở ReferenceApiTest.
 *
 * LUỒNG:
 *  1. Mỗi yêu cầu đi qua AuthInterceptor: gắn "Authorization: Bearer <accessToken>" nếu đang có token.
 *  2. Server trả 401 (access token hết hạn 15 phút, hoặc bị thu hồi): TokenAuthenticator gọi SessionManager.refreshIfStale. Hàm này
 *     DÙNG KHÓA nên nhiều yêu cầu cùng 401 chỉ làm mới một lần; yêu cầu đến sau thấy token đã mới thì dùng luôn (KHÔNG gọi làm mới thêm,
 *     vì mỗi refresh token chỉ dùng được một lần, gọi trùng sẽ bị coi là bị đánh cắp và cả thiết bị bị đăng xuất).
 *  3. Làm mới thành công: lưu CẢ HAI token mới (refresh token cũ đã hết tác dụng) rồi gửi lại yêu cầu ban đầu.
 *  4. Làm mới bị 401 (refresh token hỏng/hết hạn/bị thu hồi): xóa token, gọi onSessionExpired (app đưa người dùng về màn Đăng nhập).
 *  5. Làm mới lỗi mạng hoặc 5xx/429: KHÔNG xóa phiên (chỉ là lỗi tạm thời), yêu cầu thất bại với IOException để app báo "lỗi mạng".
 *
 * Trên Android, TokenStore nên bọc EncryptedSharedPreferences (xem docs/android-guide.md).
 */
public final class PairUpAuth {

    private PairUpAuth() {
    }

    // ------------------------------------------------------------------ lưu token

    /** Nơi lưu token. Trên Android: EncryptedSharedPreferences (KHÔNG dùng SharedPreferences thường, token nằm rõ trên máy). */
    public interface TokenStore {
        String accessToken();

        String refreshToken();

        void save(String accessToken, String refreshToken);

        void clear();
    }

    /** Bản trong bộ nhớ, dùng cho test. */
    public static class InMemoryTokenStore implements TokenStore {
        private volatile String access;
        private volatile String refresh;

        @Override
        public String accessToken() {
            return access;
        }

        @Override
        public String refreshToken() {
            return refresh;
        }

        @Override
        public void save(String accessToken, String refreshToken) {
            this.access = accessToken;
            this.refresh = refreshToken;
        }

        @Override
        public void clear() {
            this.access = null;
            this.refresh = null;
        }
    }

    // ------------------------------------------------------------------ làm mới token

    /** Giữ phiên đăng nhập: cấp token còn hạn, làm mới khi cần. Cũng là TokenProvider cho PairUpStompClient (WebSocket). */
    public static final class SessionManager implements PairUpStompClient.TokenProvider {

        private static final Pattern EXP = Pattern.compile("\"exp\"\\s*:\\s*(\\d+)");

        private final PairUpApi bareApi;                  // KHÔNG đi qua AuthInterceptor/Authenticator (tránh vòng lặp khi làm mới)
        private final TokenStore store;
        private final Runnable onSessionExpired;

        public SessionManager(PairUpApi bareApi, TokenStore store, Runnable onSessionExpired) {
            this.bareApi = bareApi;
            this.store = store;
            this.onSessionExpired = onSessionExpired;
        }

        /** Gọi sau khi đăng nhập hoặc xác nhận email thành công (nhận AuthResponse): lưu cả hai token. */
        public void onLoggedIn(AuthResponse r) {
            store.save(r.accessToken, r.refreshToken);
        }

        /** Gọi khi người dùng bấm Đăng xuất (sau khi gọi API logout): xóa token trên máy. */
        public void onLoggedOut() {
            store.clear();
        }

        /**
         * Cấp access token cho WebSocket. Token còn hạn thì trả luôn; sắp hết hạn (còn dưới 30 giây) hoặc forceRefresh thì làm mới trước.
         * Ném AuthLostException nếu phải đăng nhập lại, IOException nếu lỗi mạng tạm thời.
         */
        @Override
        public synchronized String accessToken(boolean forceRefresh) throws Exception {
            String token = store.accessToken();
            if (token == null) {
                throw new AuthLostException("chưa đăng nhập");
            }
            if (!forceRefresh && !expiresWithin(token, 30)) {
                return token;
            }
            return refreshLocked();
        }

        /**
         * Cho TokenAuthenticator: {@code sentToken} là token vừa bị server từ chối. Nếu trong lúc chờ khóa, luồng khác đã làm mới
         * (token trong kho khác sentToken) thì dùng luôn token mới đó, KHÔNG làm mới lần nữa.
         */
        synchronized String refreshIfStale(String sentToken) throws Exception {
            String current = store.accessToken();
            if (current != null && !current.equals(sentToken)) {
                return current;
            }
            return refreshLocked();
        }

        private String refreshLocked() throws Exception {
            String refreshToken = store.refreshToken();
            if (refreshToken == null) {
                expire();
                throw new AuthLostException("chưa đăng nhập");
            }
            retrofit2.Response<AuthResponse> r = bareApi.refresh(new RefreshRequest(refreshToken)).execute();   // IOException: mạng, giữ phiên
            if (r.isSuccessful() && r.body() != null) {
                store.save(r.body().accessToken, r.body().refreshToken);                  // thay CẢ HAI token
                return r.body().accessToken;
            }
            if (r.code() == 401 || r.code() == 403) {                                      // INVALID_REFRESH, REFRESH_REUSED, ACCOUNT_BANNED
                expire();
                throw new AuthLostException("phiên đăng nhập hết hạn: HTTP " + r.code());
            }
            throw new IOException("Làm mới token thất bại tạm thời: HTTP " + r.code());    // 429, 5xx: thử lại sau, đừng đăng xuất
        }

        private void expire() {
            store.clear();
            onSessionExpired.run();
        }

        /** Token (JWT) còn dưới {@code seconds} giây nữa là hết hạn? Đọc claim "exp" trong phần nội dung, không cần khóa. */
        static boolean expiresWithin(String jwt, long seconds) {
            try {
                String[] parts = jwt.split("\\.");
                String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
                Matcher m = EXP.matcher(payload);
                return !m.find() || Long.parseLong(m.group(1)) - System.currentTimeMillis() / 1000 < seconds;
            } catch (RuntimeException e) {
                return true;                                                                // không đọc được: coi như cần làm mới
            }
        }
    }

    // ------------------------------------------------------------------ OkHttp

    /** Gắn header Authorization vào mọi yêu cầu nếu đang có token (API công khai bỏ qua header này cũng không sao). */
    public static final class AuthInterceptor implements Interceptor {
        private final TokenStore store;

        public AuthInterceptor(TokenStore store) {
            this.store = store;
        }

        @Override
        public Response intercept(Chain chain) throws IOException {
            Request request = chain.request();
            String token = store.accessToken();
            if (token != null && request.header("Authorization") == null) {
                request = request.newBuilder().header("Authorization", "Bearer " + token).build();
            }
            return chain.proceed(request);
        }
    }

    /** OkHttp gọi khi nhận 401: làm mới token rồi gửi lại yêu cầu. Trả null nghĩa là bỏ cuộc (yêu cầu trả 401 về cho app). */
    public static final class TokenAuthenticator implements Authenticator {
        private final SessionManager session;

        public TokenAuthenticator(SessionManager session) {
            this.session = session;
        }

        @Override
        public Request authenticate(Route route, Response response) throws IOException {
            // 401 của chính các API đăng nhập/làm mới (ví dụ INVALID_CREDENTIALS) là lỗi thật, không phải token hết hạn: đừng thử làm mới
            if (response.request().url().encodedPath().contains("/api/auth/")) {
                return null;
            }
            if (attempts(response) >= 2) {
                return null;                                                                // đã thử lại rồi vẫn 401: bỏ cuộc, tránh lặp vô hạn
            }
            String sent = bearerOf(response.request());
            if (sent == null) {
                return null;                                                                // yêu cầu không mang token (chưa đăng nhập, hoặc vừa đăng xuất): không có gì để làm mới
            }
            try {
                String fresh = session.refreshIfStale(sent);
                return response.request().newBuilder().header("Authorization", "Bearer " + fresh).build();
            } catch (AuthLostException e) {
                return null;                                                                // phiên hết: app đã được báo qua onSessionExpired
            } catch (IOException e) {
                throw e;                                                                    // lỗi mạng: yêu cầu thất bại, KHÔNG đăng xuất
            } catch (Exception e) {
                throw new IOException(e);
            }
        }

        private static String bearerOf(Request request) {
            String h = request.header("Authorization");
            return h != null && h.startsWith("Bearer ") ? h.substring(7) : null;
        }

        private static int attempts(Response response) {
            int n = 1;
            while ((response = response.priorResponse()) != null) {
                n++;
            }
            return n;
        }
    }

    // ------------------------------------------------------------------ lỗi

    /** Đọc lỗi chuẩn {code, message, details} từ một phản hồi lỗi. Phản hồi không có nội dung (ví dụ 401 chưa đăng nhập) trả code "HTTP_<mã>". */
    public static ApiError parseError(retrofit2.Response<?> response) {
        ApiError error = null;
        try {
            if (response.errorBody() != null) {
                String text = response.errorBody().string();
                if (!text.isEmpty()) {
                    error = new Gson().fromJson(text, ApiError.class);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // nội dung không phải JSON lỗi chuẩn
        }
        if (error == null || error.code == null) {
            error = new ApiError();
            error.code = "HTTP_" + response.code();
        }
        return error;
    }

    // ------------------------------------------------------------------ lắp ráp

    /** Mọi thứ app cần: gọi API, quản lý phiên, và OkHttpClient (dùng chung cho PairUpStompClient). */
    public static final class Client {
        public final PairUpApi api;
        public final SessionManager session;
        public final OkHttpClient http;

        Client(PairUpApi api, SessionManager session, OkHttpClient http) {
            this.api = api;
            this.session = session;
            this.http = http;
        }
    }

    /**
     * @param baseUrl          phải kết thúc bằng "/", ví dụ "http://10.0.2.2:8080/"
     * @param onSessionExpired chạy khi hết cách làm mới token: xóa dữ liệu cục bộ và đưa người dùng về màn Đăng nhập (nhớ chuyển sang luồng chính)
     */
    public static Client create(String baseUrl, TokenStore store, Runnable onSessionExpired) {
        OkHttpClient plain = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
        PairUpApi bare = retrofit(baseUrl, plain).create(PairUpApi.class);
        SessionManager session = new SessionManager(bare, store, onSessionExpired);
        OkHttpClient authed = plain.newBuilder()
                .addInterceptor(new AuthInterceptor(store))
                .authenticator(new TokenAuthenticator(session))
                .build();
        return new Client(retrofit(baseUrl, authed).create(PairUpApi.class), session, authed);
    }

    private static Retrofit retrofit(String baseUrl, OkHttpClient http) {
        return new Retrofit.Builder().baseUrl(baseUrl).client(http)
                .addConverterFactory(GsonConverterFactory.create()).build();
    }
}
