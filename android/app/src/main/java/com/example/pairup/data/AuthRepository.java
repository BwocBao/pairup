package com.example.pairup.data;

import com.example.pairup.core.DeviceNames;
import com.example.pairup.core.reminder.ReminderScheduler;
import com.example.pairup.network.ApiClient;
import com.example.pairup.call.CallController;
import com.example.pairup.push.PushTokens;
import com.example.pairup.network.ApiModels.AuthResponse;
import com.example.pairup.network.ApiModels.ChangePasswordRequest;
import com.example.pairup.network.ApiModels.EmailRequest;
import com.example.pairup.network.ApiModels.LoginRequest;
import com.example.pairup.network.ApiModels.RegisterRequest;
import com.example.pairup.network.ApiModels.RegisterResponse;
import com.example.pairup.network.ApiModels.ResetPasswordRequest;
import com.example.pairup.network.ApiModels.ResetTokenResponse;
import com.example.pairup.network.ApiModels.Session;
import com.example.pairup.network.ApiModels.VerifyEmailRequest;
import com.example.pairup.network.ApiModels.VerifyResetCodeRequest;
import com.example.pairup.network.PairUpApi;
import com.example.pairup.network.PairUpAuth;
import retrofit2.Call;
import retrofit2.Response;
import androidx.annotation.NonNull;
import java.util.List;


/**
 * Tầng dữ liệu cho tài khoản: đăng ký, xác nhận email, đăng nhập, quên mật khẩu, đổi mật khẩu, thiết bị đăng nhập, đăng xuất.
 *
 * <p>Retrofit gọi bất đồng bộ; mọi callback được đẩy về main thread để ViewModel/fragment
 * cập nhật UI an toàn. Lỗi server được đổi thành câu tiếng Việt hiển thị được ngay
 * (xem {@link AuthErrors}); nếu cần xử lý riêng theo mã lỗi thì ghi đè
 * {@link Callback#onError(String, String)}.</p>
 *
 * <p>Token chỉ được lưu/xóa ở đây (qua {@link PairUpAuth.SessionManager}): đăng nhập, xác nhận email và
 * đổi mật khẩu thành công thì lưu cặp token mới; đăng xuất thì xóa. Màn hình không đụng tới token.</p>
 */
public final class AuthRepository {

    public interface Callback<T> {
        void onSuccess(T data);

        void onError(String message);

        /**
         * Lỗi kèm mã ổn định của server ({@code code} rỗng khi lỗi mạng). Mặc định chuyển về {@link #onError(String)};
         * ghi đè khi cần phân biệt (ví dụ EMAIL_NOT_VERIFIED, INVALID_CODE).
         */
        default void onError(String code, String message) {
            onError(message);
        }
    }

    private final PairUpApi api;
    private final PairUpAuth.SessionManager session;

    public AuthRepository() {
        ApiClient client = ApiClient.get();
        this.api = client.api();
        this.session = client.session();
    }

    // ------------------------------------------------------------------ đăng ký, xác nhận email

    /** Tạo tài khoản (chưa có token, server gửi mã 6 số tới email). */
    public void register(RegisterRequest request, Callback<RegisterResponse> callback) {
        api.register(request).enqueue(new ResultCallback<>(callback, false));
    }

    /** Xác nhận email: thành công là đã đăng nhập, token được lưu lại ngay. */
    public void verifyEmail(String email, String code, String deviceName,
                            Callback<AuthResponse> callback) {
        api.verifyEmail(new VerifyEmailRequest(email, code, deviceName))
                .enqueue(new ResultCallback<AuthResponse>(callback, false) {
                    @Override
                    void deliver(AuthResponse data) {
                        session.onLoggedIn(data);
                        super.deliver(data);
                    }
                });
    }

    /** Gửi lại mã xác nhận (server trả 204, không có nội dung). */
    public void resendVerification(String email, Callback<Void> callback) {
        api.resendVerification(new EmailRequest(email))
                .enqueue(new ResultCallback<>(callback, true));
    }

    // ------------------------------------------------------------------ đăng nhập

    /**
     * Đăng nhập bằng email và mật khẩu. Thành công: token được lưu, trả {@link AuthResponse} (có cả hồ sơ {@code user}).
     * Lỗi thường gặp: INVALID_CREDENTIALS (sai email hoặc mật khẩu), EMAIL_NOT_VERIFIED (chưa xác nhận email),
     * ACCOUNT_BANNED, TOO_MANY_REQUESTS.
     */
    public void login(String email, String password, Callback<AuthResponse> callback) {
        api.login(new LoginRequest(email, password, DeviceNames.current()))
                .enqueue(new ResultCallback<AuthResponse>(callback, false) {
                    @Override
                    void deliver(AuthResponse data) {
                        session.onLoggedIn(data);
                        super.deliver(data);
                    }
                });
    }

    // ------------------------------------------------------------------ quên mật khẩu (3 bước)

    /**
     * Bước 1 (và "Gửi lại mã"): xin mã 6 số gửi về email. Server luôn trả 204 dù email có tồn tại hay không (không lộ
     * email nào đã đăng ký), nên app chỉ biết "đã yêu cầu gửi". Gửi lại cách nhau tối thiểu 60 giây, tối đa 3 mã mỗi giờ.
     */
    public void forgotPassword(String email, Callback<Void> callback) {
        api.forgotPassword(new EmailRequest(email)).enqueue(new ResultCallback<>(callback, true));
    }

    /** Bước 2: kiểm tra mã. Đúng thì trả resetToken (dùng một lần, sống 10 phút) cho bước 3; sai 5 lần thì mã bị hủy. */
    public void verifyResetCode(String email, String code, Callback<ResetTokenResponse> callback) {
        api.verifyResetCode(new VerifyResetCodeRequest(email, code))
                .enqueue(new ResultCallback<>(callback, false));
    }

    /** Bước 3: đặt mật khẩu mới bằng resetToken. Thành công thì MỌI thiết bị bị đăng xuất, phải đăng nhập lại. */
    public void resetPassword(String resetToken, String newPassword, Callback<Void> callback) {
        api.resetPassword(new ResetPasswordRequest(resetToken, newPassword))
                .enqueue(new ResultCallback<>(callback, true));
    }

    // ------------------------------------------------------------------ đổi mật khẩu (đang đăng nhập)

    /**
     * Đổi mật khẩu trong Cài đặt. Server thu hồi mọi phiên khác và cấp cặp token MỚI cho máy này: lưu ngay để máy này
     * vẫn đăng nhập. Lỗi INVALID_CURRENT_PASSWORD khi nhập sai mật khẩu hiện tại.
     */
    public void changePassword(String currentPassword, String newPassword, Callback<AuthResponse> callback) {
        api.changePassword(new ChangePasswordRequest(currentPassword, newPassword, DeviceNames.current()))
                .enqueue(new ResultCallback<AuthResponse>(callback, false) {
                    @Override
                    void deliver(AuthResponse data) {
                        session.onLoggedIn(data);
                        super.deliver(data);
                    }
                });
    }

    // ------------------------------------------------------------------ thiết bị đăng nhập

    /** Các thiết bị đang đăng nhập, mới hoạt động nhất trước. Máy này có {@code current = true}. */
    public void sessions(Callback<List<Session>> callback) {
        api.sessions().enqueue(new ResultCallback<>(callback, false));
    }

    /** Đăng xuất khỏi MỘT thiết bị khác (thu hồi phiên có mã {@code familyId}). Thiết bị đó đã bị đăng xuất rồi thì server vẫn trả thành công. */
    public void revokeSession(String familyId, Callback<Void> callback) {
        api.revokeSession(familyId).enqueue(new ResultCallback<>(callback, true));
    }

    /**
     * Đăng xuất khỏi TẤT CẢ thiết bị khác, giữ lại máy này, bằng MỘT yêu cầu ({@code POST /api/auth/logout-all?keepCurrent=true}).
     * Không có thiết bị khác thì server vẫn trả thành công. Token của máy này không đổi.
     */
    public void logoutOthers(Callback<Void> callback) {
        api.logoutOthers().enqueue(new ResultCallback<>(callback, true));
    }

    // ------------------------------------------------------------------ đăng xuất

    /**
     * Đăng xuất máy này. Gọi API để server thu hồi phiên, nhưng token trên máy LUÔN bị xóa dù API lỗi (mất mạng, token đã hết hạn):
     * người dùng đã chọn đăng xuất thì máy này không được giữ phiên. Luôn báo thành công.
     */
    public void logout(Callback<Void> callback) {
        // gỡ mã thông báo đẩy của máy này TRƯỚC (cần token còn hiệu lực), rồi mới thu hồi phiên
        PushTokens.unregister(() -> api.logout().enqueue(new retrofit2.Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                finish();
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                finish();
            }

            private void finish() {
                session.onLoggedOut();
                ChatRealtime.stopIfInitialized();
                PushTokens.onLoggedOut();
                CallController.onLoggedOut();
                com.example.pairup.match.MatchController.onLoggedOut();
                ReminderScheduler.onLoggedOut();
                postSuccess(callback, null);
            }
        }));
    }

    /** Xóa token trên máy mà không gọi server (phiên đã bị thu hồi phía server, ví dụ sau khi đặt lại mật khẩu). */
    public void clearLocalSession() {
        session.onLoggedOut();
        ChatRealtime.stopIfInitialized();
        PushTokens.onLoggedOut();
        CallController.onLoggedOut();
        com.example.pairup.match.MatchController.onLoggedOut();
        ReminderScheduler.onLoggedOut();
    }

    // ------------------------------------------------------------------ nội bộ

    private <T> void postSuccess(Callback<T> callback, T data) {
        ResultCallback.postSuccess(callback, data);
    }
}
