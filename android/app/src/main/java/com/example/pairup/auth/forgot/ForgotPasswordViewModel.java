package com.example.pairup.auth.forgot;

import android.os.SystemClock;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.ResetTokenResponse;

/**
 * Dữ liệu và các lời gọi API của luồng quên mật khẩu (3 bước dùng chung một ViewModel của {@link ForgotPasswordActivity}).
 *
 * <p>Luồng với server: {@code forgot-password} (gửi mã về email) → {@code verify-reset-code} (đúng mã thì nhận {@code resetToken})
 * → {@code reset-password} (dùng resetToken đặt mật khẩu mới). Email và resetToken chỉ nằm ở đây, không để trong Activity hay Fragment.</p>
 *
 * <p>Giới hạn của server: gửi lại mã cách nhau tối thiểu {@value #RESEND_COOLDOWN_SECONDS} giây (tối đa 3 mã mỗi giờ), mã sống 10 phút
 * và hủy sau 5 lần nhập sai, resetToken dùng một lần và sống 10 phút.</p>
 */
public class ForgotPasswordViewModel extends ViewModel {

    /** Khoảng chờ tối thiểu giữa hai lần gửi mã của server. Bộ đếm "Gửi lại mã sau" của màn bước 2 dùng đúng số này. */
    public static final long RESEND_COOLDOWN_SECONDS = 60L;

    private static final String CODE_INVALID = "INVALID_CODE";

    private final AuthRepository repository;

    // ------------------------------------------------------------------ trạng thái cho UI

    private final MutableLiveData<Boolean> sendBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Boolean>> sendSuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> sendError = new MutableLiveData<>();

    private final MutableLiveData<Boolean> resendBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Long>> resendSuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> resendError = new MutableLiveData<>();

    private final MutableLiveData<Boolean> verifyBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Boolean>> verifySuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> verifyError = new MutableLiveData<>();

    private final MutableLiveData<Boolean> resetBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Boolean>> resetSuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> resetError = new MutableLiveData<>();
    /** resetToken sai hoặc hết hạn: phải quay về bước 1 xin mã mới. */
    private final MutableLiveData<Event<String>> resetExpired = new MutableLiveData<>();

    // ------------------------------------------------------------------ dữ liệu luồng

    private String email = "";
    private String resetToken;
    /** Email đã được gửi mã gần nhất và lúc gửi (đồng hồ chạy từ lúc máy khởi động), để tránh xin mã lại khi server còn đang chờ. */
    private String codeSentTo = "";
    private long codeSentAtMs;

    public ForgotPasswordViewModel() {
        this(new AuthRepository());
    }

    ForgotPasswordViewModel(AuthRepository repository) {
        this.repository = repository;
    }

    /** Khôi phục email khi Activity được tạo lại sau khi hệ thống đã thu hồi tiến trình (resetToken thì mất, phải xin lại). */
    public void restoreEmail(String email) {
        if (this.email.isEmpty() && email != null) {
            this.email = email;
        }
    }

    // ------------------------------------------------------------------ bước 1: gửi mã

    /**
     * Gửi mã về {@code email}. Nếu vừa gửi mã cho đúng email này chưa đầy 60 giây (người dùng bấm "Nhập lại" rồi gửi tiếp) thì KHÔNG gọi
     * server nữa mà sang thẳng bước 2, vì server sẽ từ chối do còn trong thời gian chờ và mã trong hộp thư vẫn dùng được.
     */
    public void sendCode(String email) {
        if (Boolean.TRUE.equals(sendBusy.getValue())) {
            return;
        }
        String normalized = email != null ? email.trim() : "";
        if (normalized.equalsIgnoreCase(codeSentTo) && !codeSentTo.isEmpty() && !cooldownPassed()) {
            this.email = normalized;
            sendSuccess.setValue(new Event<>(true));
            return;
        }

        sendBusy.setValue(true);
        repository.forgotPassword(normalized, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                ForgotPasswordViewModel.this.email = normalized;
                markCodeSent(normalized);
                sendBusy.setValue(false);
                sendSuccess.setValue(new Event<>(true));
            }

            @Override
            public void onError(String message) {
                sendBusy.setValue(false);
                sendError.setValue(new Event<>(message));
            }
        });
    }

    /** "Gửi lại mã" ở bước 2. Thành công trả số giây phải chờ trước lần gửi tiếp theo. */
    public void resendCode() {
        if (Boolean.TRUE.equals(resendBusy.getValue())) {
            return;
        }
        if (email.isEmpty()) {
            resendError.setValue(new Event<>("Chưa có email để gửi lại mã."));
            return;
        }
        resendBusy.setValue(true);
        repository.forgotPassword(email, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                markCodeSent(email);
                resendBusy.setValue(false);
                resendSuccess.setValue(new Event<>(RESEND_COOLDOWN_SECONDS));
            }

            @Override
            public void onError(String message) {
                resendBusy.setValue(false);
                resendError.setValue(new Event<>(message));
            }
        });
    }

    // ------------------------------------------------------------------ bước 2: kiểm tra mã

    /** Kiểm tra mã 6 số. Đúng thì giữ resetToken để dùng ở bước 3 và báo thành công. */
    public void verifyCode(String code) {
        if (Boolean.TRUE.equals(verifyBusy.getValue())) {
            return;
        }
        if (email.isEmpty()) {
            verifyError.setValue(new Event<>("Chưa có email để xác nhận. Vui lòng nhập lại email."));
            return;
        }
        verifyBusy.setValue(true);
        repository.verifyResetCode(email, code, new AuthRepository.Callback<ResetTokenResponse>() {
            @Override
            public void onSuccess(ResetTokenResponse data) {
                resetToken = data.resetToken;
                verifyBusy.setValue(false);
                verifySuccess.setValue(new Event<>(true));
            }

            @Override
            public void onError(String message) {
                verifyBusy.setValue(false);
                verifyError.setValue(new Event<>(message));
            }
        });
    }

    // ------------------------------------------------------------------ bước 3: đặt mật khẩu mới

    /**
     * Đặt mật khẩu mới. Thành công thì server đã đăng xuất MỌI thiết bị, nên token còn trên máy này (nếu người dùng vào luồng này từ màn
     * Đổi mật khẩu khi đang đăng nhập) cũng vô dụng: xóa đi để app không tưởng mình còn đăng nhập.
     */
    public void resetPassword(String newPassword) {
        if (Boolean.TRUE.equals(resetBusy.getValue())) {
            return;
        }
        if (resetToken == null) {
            resetExpired.setValue(new Event<>("Phiên đặt lại mật khẩu đã hết hạn. Vui lòng yêu cầu mã mới."));
            return;
        }
        resetBusy.setValue(true);
        repository.resetPassword(resetToken, newPassword, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                resetToken = null;
                repository.clearLocalSession();
                resetBusy.setValue(false);
                resetSuccess.setValue(new Event<>(true));
            }

            @Override
            public void onError(String message) {
                resetBusy.setValue(false);
                resetError.setValue(new Event<>(message));
            }

            @Override
            public void onError(String code, String message) {
                if (CODE_INVALID.equals(code)) {
                    // resetToken sai, đã dùng hoặc quá 10 phút: không thử lại được, phải xin mã mới
                    resetToken = null;
                    resetBusy.setValue(false);
                    resetExpired.setValue(new Event<>("Phiên đặt lại mật khẩu đã hết hạn. Vui lòng yêu cầu mã mới."));
                    return;
                }
                onError(message);
            }
        });
    }

    // ------------------------------------------------------------------ nội bộ

    private void markCodeSent(String to) {
        codeSentTo = to;
        codeSentAtMs = SystemClock.elapsedRealtime();
    }

    /**
     * Còn bao nhiêu giây nữa server mới cho gửi lại mã tới email hiện tại (0 nếu đã được). Màn bước 2 dùng để đếm ngược
     * đúng thời gian thật, kể cả khi người dùng quay về bước 1 rồi sang lại bước 2.
     */
    public long resendRemainingSeconds() {
        if (codeSentTo.isEmpty()) {
            return RESEND_COOLDOWN_SECONDS;
        }
        long leftMs = RESEND_COOLDOWN_SECONDS * 1000L - (SystemClock.elapsedRealtime() - codeSentAtMs);
        return Math.max(0L, (leftMs + 999L) / 1000L);
    }

    private boolean cooldownPassed() {
        return SystemClock.elapsedRealtime() - codeSentAtMs >= RESEND_COOLDOWN_SECONDS * 1000L;
    }

    // ------------------------------------------------------------------ getter

    public String getEmail() {
        return email;
    }

    public LiveData<Boolean> getSendBusy() {
        return sendBusy;
    }

    public LiveData<Event<Boolean>> getSendSuccess() {
        return sendSuccess;
    }

    public LiveData<Event<String>> getSendError() {
        return sendError;
    }

    public LiveData<Boolean> getResendBusy() {
        return resendBusy;
    }

    public LiveData<Event<Long>> getResendSuccess() {
        return resendSuccess;
    }

    public LiveData<Event<String>> getResendError() {
        return resendError;
    }

    public LiveData<Boolean> getVerifyBusy() {
        return verifyBusy;
    }

    public LiveData<Event<Boolean>> getVerifySuccess() {
        return verifySuccess;
    }

    public LiveData<Event<String>> getVerifyError() {
        return verifyError;
    }

    public LiveData<Boolean> getResetBusy() {
        return resetBusy;
    }

    public LiveData<Event<Boolean>> getResetSuccess() {
        return resetSuccess;
    }

    public LiveData<Event<String>> getResetError() {
        return resetError;
    }

    public LiveData<Event<String>> getResetExpired() {
        return resetExpired;
    }
}
