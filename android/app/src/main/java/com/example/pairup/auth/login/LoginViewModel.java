package com.example.pairup.auth.login;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.pairup.core.Event;
import com.example.pairup.data.AuthErrors;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AuthResponse;

/**
 * Trạng thái màn Đăng nhập: gọi {@link AuthRepository#login} và báo kết quả cho {@link LoginActivity}.
 *
 * <p>Thành công thì token đã được lưu trong repository, màn hình chỉ việc mở màn chính. Lỗi hiển thị bằng câu tiếng Việt
 * đã dịch sẵn; riêng chưa xác nhận email còn có sự kiện riêng để màn hình dẫn người dùng sang bước xác nhận.</p>
 */
public class LoginViewModel extends ViewModel {

    private final AuthRepository repository;

    private final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<AuthResponse>> success = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> emailNotVerified = new MutableLiveData<>();

    public LoginViewModel() {
        this(new AuthRepository());
    }

    LoginViewModel(AuthRepository repository) {
        this.repository = repository;
    }

    /** Đăng nhập. Bấm liên tiếp khi đang xử lý thì bỏ qua lần sau (tránh gửi hai lần, tránh chạm giới hạn đăng nhập sai). */
    public void login(String email, String password) {
        if (Boolean.TRUE.equals(busy.getValue())) {
            return;
        }
        busy.setValue(true);
        repository.login(email, password, new AuthRepository.Callback<AuthResponse>() {
            @Override
            public void onSuccess(AuthResponse data) {
                busy.setValue(false);
                success.setValue(new Event<>(data));
            }

            @Override
            public void onError(String message) {
                busy.setValue(false);
                error.setValue(new Event<>(message));
            }

            @Override
            public void onError(String code, String message) {
                if (AuthErrors.EMAIL_NOT_VERIFIED.equals(code)) {
                    busy.setValue(false);
                    emailNotVerified.setValue(new Event<>(message));
                    return;
                }
                onError(message);
            }
        });
    }

    public LiveData<Boolean> getBusy() {
        return busy;
    }

    public LiveData<Event<AuthResponse>> getSuccess() {
        return success;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }

    /** Chưa xác nhận email: nội dung là câu hướng dẫn hiển thị cho người dùng. */
    public LiveData<Event<String>> getEmailNotVerified() {
        return emailNotVerified;
    }
}
