package com.example.pairup.auth.register;

import android.os.Build;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;


import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AuthResponse;
import com.example.pairup.network.ApiModels.RegisterRequest;
import com.example.pairup.network.ApiModels.RegisterResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * Giữ toàn bộ dữ liệu người dùng nhập trong luồng đăng ký và gọi {@link AuthRepository}.
 *
 * <p>Activity tạo ViewModel một lần, 4 fragment dùng chung nên dữ liệu không mất khi
 * chuyển bước/xoay màn hình, và Activity không phải giữ mật khẩu.</p>
 *
 * <p>Thứ tự luồng: tài khoản (1) → trình độ (2) → mục tiêu (3) → gọi API đăng ký →
 * xác nhận email (4). Phải gom đủ dữ liệu mới gọi đăng ký vì
 * {@code POST /api/auth/register} nhận tất cả trường trong một lần và trình độ
 * không sửa được sau đó.</p>
 */
public class RegisterViewModel extends ViewModel {

    private static final int DEFAULT_DAILY_GOAL_MINUTES = 10;
    private static final long DEFAULT_RESEND_AFTER_SECONDS = 60L;
    private static final int MAX_DEVICE_NAME_LENGTH = 100;

    private final AuthRepository repository;

    // ------------------------------------------------------------------ trạng thái cho UI

    private final MutableLiveData<Boolean> registerBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<RegisterResponse>> registerSuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> registerError = new MutableLiveData<>();

    private final MutableLiveData<Boolean> verifyBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<AuthResponse>> verifySuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> verifyError = new MutableLiveData<>();

    private final MutableLiveData<Boolean> resendBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Long>> resendSuccess = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> resendError = new MutableLiveData<>();

    // ------------------------------------------------------------------ dữ liệu form

    private String displayName = "";
    private String email = "";
    private String password = "";
    private String levelCode = "";
    private String levelLabel = "";

    private final ArrayList<String> goalCodes = new ArrayList<>();
    private final ArrayList<String> goalLabels = new ArrayList<>();

    private int dailyGoalMinutes = DEFAULT_DAILY_GOAL_MINUTES;
    private long resendAfterSeconds = DEFAULT_RESEND_AFTER_SECONDS;

    public RegisterViewModel() {
        this(new AuthRepository());
    }

    RegisterViewModel(AuthRepository repository) {
        this.repository = repository;
    }

    // ------------------------------------------------------------------ bước 1: tài khoản

    public void saveAccount(String displayName, String email, String password) {
        this.displayName = displayName != null ? displayName.trim() : "";
        this.email = email != null ? email.trim() : "";
        this.password = password != null ? password : "";
    }

    // ------------------------------------------------------------------ bước 2: trình độ

    public void saveLevel(String levelCode, String levelLabel) {
        this.levelCode = levelCode != null ? levelCode : "";
        this.levelLabel = levelLabel != null ? levelLabel : "";
    }

    // ------------------------------------------------------------------ bước 3: mục tiêu

    public void saveGoals(List<String> codes, List<String> labels, int dailyGoalMinutes) {
        goalCodes.clear();
        if (codes != null) {
            goalCodes.addAll(codes);
        }
        goalLabels.clear();
        if (labels != null) {
            goalLabels.addAll(labels);
        }
        this.dailyGoalMinutes = dailyGoalMinutes;
    }

    /** Gửi một lần đủ dữ liệu đăng ký. Kết quả báo qua {@link #getRegisterSuccess()}/{@link #getRegisterError()}. */
    public void register() {
        if (Boolean.TRUE.equals(registerBusy.getValue())) {
            return;
        }
        if (displayName.isEmpty() || email.isEmpty() || password.isEmpty() || levelCode.isEmpty()) {
            registerError.setValue(new Event<>(
                    "Thông tin đăng ký chưa đầy đủ. Vui lòng kiểm tra lại."));
            return;
        }

        registerBusy.setValue(true);

        RegisterRequest request = new RegisterRequest(email, password, displayName, levelCode);
        if (!goalCodes.isEmpty()) {
            request.goals = new ArrayList<>(goalCodes);
        }
        request.dailyGoalMinutes = dailyGoalMinutes;

        repository.register(request, new AuthRepository.Callback<RegisterResponse>() {
            @Override
            public void onSuccess(RegisterResponse data) {
                registerBusy.setValue(false);
                if (data != null && data.resendAfterSeconds > 0) {
                    resendAfterSeconds = data.resendAfterSeconds;
                }
                registerSuccess.setValue(new Event<>(data));
            }

            @Override
            public void onError(String message) {
                registerBusy.setValue(false);
                registerError.setValue(new Event<>(message));
            }
        });
    }

    // ------------------------------------------------------------------ bước 4: xác nhận email

    /** Xác nhận mã 6 số. Thành công là đã đăng nhập (token đã được lưu ở repository). */
    public void verifyEmail(String code) {
        if (Boolean.TRUE.equals(verifyBusy.getValue())) {
            return;
        }
        if (email.isEmpty()) {
            verifyError.setValue(new Event<>("Chưa có email để xác nhận. Vui lòng đăng ký lại."));
            return;
        }

        verifyBusy.setValue(true);
        repository.verifyEmail(email, code, deviceName(), new AuthRepository.Callback<AuthResponse>() {
            @Override
            public void onSuccess(AuthResponse data) {
                verifyBusy.setValue(false);
                verifySuccess.setValue(new Event<>(data));
            }

            @Override
            public void onError(String message) {
                verifyBusy.setValue(false);
                verifyError.setValue(new Event<>(message));
            }
        });
    }

    /** Gửi lại mã; thành công trả về số giây phải chờ trước lần gửi tiếp theo. */
    public void resendVerification() {
        if (Boolean.TRUE.equals(resendBusy.getValue())) {
            return;
        }
        if (email.isEmpty()) {
            resendError.setValue(new Event<>("Chưa có email để gửi lại mã."));
            return;
        }

        resendBusy.setValue(true);
        repository.resendVerification(email, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                resendBusy.setValue(false);
                resendSuccess.setValue(new Event<>(resendAfterSeconds));
            }

            @Override
            public void onError(String message) {
                resendBusy.setValue(false);
                resendError.setValue(new Event<>(message));
            }
        });
    }

    // ------------------------------------------------------------------ getter

    public LiveData<Boolean> getRegisterBusy() {
        return registerBusy;
    }

    public LiveData<Event<RegisterResponse>> getRegisterSuccess() {
        return registerSuccess;
    }

    public LiveData<Event<String>> getRegisterError() {
        return registerError;
    }

    public LiveData<Boolean> getVerifyBusy() {
        return verifyBusy;
    }

    public LiveData<Event<AuthResponse>> getVerifySuccess() {
        return verifySuccess;
    }

    public LiveData<Event<String>> getVerifyError() {
        return verifyError;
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

    public String getDisplayName() {
        return displayName;
    }

    public String getEmail() {
        return email;
    }

    public String getLevelLabel() {
        return levelLabel;
    }

    public ArrayList<String> getGoalLabels() {
        return new ArrayList<>(goalLabels);
    }

    public int getDailyGoalMinutes() {
        return dailyGoalMinutes;
    }

    public long getResendAfterSeconds() {
        return resendAfterSeconds;
    }

    private static String deviceName() {
        String name = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        if (name.isEmpty()) {
            name = "Android";
        }
        return name.length() > MAX_DEVICE_NAME_LENGTH
                ? name.substring(0, MAX_DEVICE_NAME_LENGTH)
                : name;
    }
}
