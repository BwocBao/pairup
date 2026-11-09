package com.example.pairup.profile.settings;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AuthResponse;

/**
 * Đổi mật khẩu khi đang đăng nhập ({@code PUT /api/users/me/password}). Server thu hồi mọi phiên khác và cấp cặp token mới cho máy này;
 * {@link AuthRepository} đã lưu cặp token mới nên màn hình chỉ việc báo thành công.
 */
public class ChangePasswordViewModel extends ViewModel {

    private final AuthRepository repository;

    private final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Boolean>> success = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    public ChangePasswordViewModel() {
        this(new AuthRepository());
    }

    ChangePasswordViewModel(AuthRepository repository) {
        this.repository = repository;
    }

    /**
     * Đổi mật khẩu. Server trả cặp token MỚI và vô hiệu hóa token cũ (các máy khác bị đăng xuất); {@code AuthRepository} đã lưu token mới nên máy này vẫn đăng nhập.
     * Đang gửi thì bỏ qua lần bấm thêm. Mật khẩu mới trùng mật khẩu cũ bị server từ chối (VALIDATION_ERROR) và câu lỗi hiện ở {@link #getError()}.
     */
    public void changePassword(String currentPassword, String newPassword) {
        if (Boolean.TRUE.equals(busy.getValue())) {
            return;
        }
        busy.setValue(true);
        repository.changePassword(currentPassword, newPassword, new AuthRepository.Callback<AuthResponse>() {
            @Override
            public void onSuccess(AuthResponse data) {
                busy.setValue(false);
                success.setValue(new Event<>(true));
            }

            @Override
            public void onError(String message) {
                busy.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
    }

    public LiveData<Boolean> getBusy() {
        return busy;
    }

    public LiveData<Event<Boolean>> getSuccess() {
        return success;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }
}
