package com.example.pairup.profile;

import android.content.ContentResolver;
import android.net.Uri;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.pairup.core.Event;
import com.example.pairup.core.ImageCompressor;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.User;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hồ sơ của người đang đăng nhập, dùng chung cho màn Hồ sơ và màn Chỉnh sửa hồ sơ (cùng lấy từ ViewModel của {@code MainActivity}): sửa ở màn này
 * thì màn kia thấy ngay mà không phải tải lại.
 *
 * <p>Việc nặng nhất là ảnh đại diện: giải mã và nén ảnh chạy ở luồng nền ({@link ImageCompressor}), rồi mới gửi lên server.</p>
 */
public class ProfileViewModel extends ViewModel {

    /** Thông báo ngắn sau một việc thành công (màn hình đổi thành câu chữ). */
    public enum Notice { SAVED, AVATAR_UPDATED, AVATAR_REMOVED }

    private final ProfileRepository repository;
    private final ExecutorService imageWorker = Executors.newSingleThreadExecutor();

    private final MutableLiveData<User> user = new MutableLiveData<>();
    private final MutableLiveData<Integer> streakDays = new MutableLiveData<>();
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> avatarBusy = new MutableLiveData<>(false);
    private final MutableLiveData<Event<Notice>> notice = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    public ProfileViewModel() {
        this(new ProfileRepository());
    }

    ProfileViewModel(ProfileRepository repository) {
        this.repository = repository;
    }

    /** Tải hồ sơ và chuỗi ngày từ server. Gọi mỗi lần mở màn Hồ sơ. Lỗi mạng thì giữ dữ liệu đang có và báo lỗi. */
    public void refresh() {
        repository.me(new AuthRepository.Callback<User>() {
            @Override
            public void onSuccess(User data) {
                user.setValue(data);
            }

            @Override
            public void onError(String message) {
                error.setValue(new Event<>(message));
            }
        });
        repository.goalToday(new AuthRepository.Callback<GoalToday>() {
            @Override
            public void onSuccess(GoalToday data) {
                streakDays.setValue(data.streak != null ? data.streak.current : 0);
            }

            @Override
            public void onError(String message) {
                // chuỗi ngày chỉ là phần phụ của màn hình: lỗi ở đây không làm phiền người dùng
            }
        });
    }

    /** Lưu tên hiển thị mới. Thành công thì cập nhật hồ sơ dùng chung và báo {@link Notice#SAVED}. */
    public void saveDisplayName(String displayName) {
        if (Boolean.TRUE.equals(saving.getValue())) {
            return;
        }
        saving.setValue(true);
        repository.updateDisplayName(displayName, new AuthRepository.Callback<User>() {
            @Override
            public void onSuccess(User data) {
                saving.setValue(false);
                user.setValue(data);
                notice.setValue(new Event<>(Notice.SAVED));
            }

            @Override
            public void onError(String message) {
                saving.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
    }

    /**
     * Đổi ảnh đại diện bằng ảnh người dùng vừa chọn ({@code uri}). Nén ở luồng nền rồi tải lên; thành công thì hồ sơ có {@code avatarUrl} mới.
     */
    public void uploadAvatar(ContentResolver resolver, Uri uri) {
        if (Boolean.TRUE.equals(avatarBusy.getValue())) {
            return;
        }
        avatarBusy.setValue(true);
        imageWorker.execute(() -> {
            byte[] jpeg;
            try {
                jpeg = ImageCompressor.toAvatarJpeg(resolver, uri);
            } catch (IOException e) {
                avatarBusy.postValue(false);
                error.postValue(new Event<>(e.getMessage()));
                return;
            }
            repository.uploadAvatar(jpeg, new AuthRepository.Callback<User>() {
                @Override
                public void onSuccess(User data) {
                    avatarBusy.setValue(false);
                    user.setValue(data);
                    notice.setValue(new Event<>(Notice.AVATAR_UPDATED));
                }

                @Override
                public void onError(String message) {
                    avatarBusy.setValue(false);
                    error.setValue(new Event<>(message));
                }
            });
        });
    }

    /** Xóa ảnh đại diện (về chữ cái đầu của tên). */
    public void deleteAvatar() {
        if (Boolean.TRUE.equals(avatarBusy.getValue())) {
            return;
        }
        avatarBusy.setValue(true);
        repository.deleteAvatar(new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                avatarBusy.setValue(false);
                User current = user.getValue();
                if (current != null) {
                    current.avatarUrl = null;
                    user.setValue(current);
                }
                notice.setValue(new Event<>(Notice.AVATAR_REMOVED));
            }

            @Override
            public void onError(String message) {
                avatarBusy.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
    }

    @Override
    protected void onCleared() {
        imageWorker.shutdown();
    }

    public LiveData<User> getUser() {
        return user;
    }

    /** Số ngày luyện liên tiếp (null khi chưa tải được). */
    public LiveData<Integer> getStreakDays() {
        return streakDays;
    }

    public LiveData<Boolean> getSaving() {
        return saving;
    }

    public LiveData<Boolean> getAvatarBusy() {
        return avatarBusy;
    }

    public LiveData<Event<Notice>> getNotice() {
        return notice;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }
}
