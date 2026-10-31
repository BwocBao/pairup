package com.example.pairup.profile.devices;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.pairup.core.DeviceNames;
import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.Session;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Danh sách thiết bị đang đăng nhập của tài khoản (dữ liệu thật từ server) và hai thao tác: đăng xuất một thiết bị khác, đăng xuất tất cả
 * thiết bị khác. Máy đang cầm luôn ở lại; muốn đăng xuất chính máy này thì dùng nút Đăng xuất trong Cài đặt.
 */
public class DevicesViewModel extends ViewModel {

    private final AuthRepository repository;

    private final MutableLiveData<DeviceSession> current = new MutableLiveData<>();
    private final MutableLiveData<List<DeviceSession>> others = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loggingOutAll = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    public DevicesViewModel() {
        this(new AuthRepository());
    }

    DevicesViewModel(AuthRepository repository) {
        this.repository = repository;
        // Trong lúc chờ server, thẻ "THIẾT BỊ NÀY" hiện tên máy đang cầm để màn hình không trống
        current.setValue(new DeviceSession("current", DeviceNames.current(), ""));
    }

    /** Tải lại danh sách từ server (gọi khi mở màn). Lỗi thì giữ danh sách đang có và báo lỗi. */
    public void load() {
        if (Boolean.TRUE.equals(loading.getValue())) {
            return;
        }
        loading.setValue(true);
        repository.sessions(new AuthRepository.Callback<List<Session>>() {
            @Override
            public void onSuccess(List<Session> sessions) {
                loading.setValue(false);
                apply(sessions);
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
    }

    /** Đăng xuất một thiết bị khác. Thành công thì bỏ nó khỏi danh sách ngay, không cần tải lại. */
    public void logout(String familyId) {
        repository.revokeSession(familyId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                List<DeviceSession> left = new ArrayList<>();
                List<DeviceSession> now = others.getValue();
                if (now != null) {
                    for (DeviceSession device : now) {
                        if (!device.id.equals(familyId)) {
                            left.add(device);
                        }
                    }
                }
                others.setValue(left);
            }

            @Override
            public void onError(String message) {
                error.setValue(new Event<>(message));
            }
        });
    }

    /**
     * Đăng xuất tất cả thiết bị khác bằng một yêu cầu. Trong lúc chạy {@link #getLoggingOutAll()} là true ("Đang đăng xuất..."). Lỗi thì tải lại
     * danh sách để thấy đúng trạng thái hiện có trên server.
     */
    public void logoutAllOthers() {
        List<DeviceSession> now = others.getValue();
        if (Boolean.TRUE.equals(loggingOutAll.getValue()) || now == null || now.isEmpty()) {
            return;
        }
        loggingOutAll.setValue(true);
        repository.logoutOthers(new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                loggingOutAll.setValue(false);
                others.setValue(Collections.emptyList());
            }

            @Override
            public void onError(String message) {
                loggingOutAll.setValue(false);
                error.setValue(new Event<>(message));
                load();
            }
        });
    }

    /** Tách máy này khỏi các thiết bị khác. Không có phiên nào đánh dấu current (hiếm) thì giữ thẻ tạm của máy. */
    private void apply(List<Session> sessions) {
        Instant now = Instant.now();
        List<DeviceSession> rest = new ArrayList<>();
        if (sessions != null) {
            for (Session session : sessions) {
                if (session.current) {
                    current.setValue(DeviceSession.from(session, now));
                } else {
                    rest.add(DeviceSession.from(session, now));
                }
            }
        }
        others.setValue(rest);
    }

    public LiveData<DeviceSession> getCurrent() {
        return current;
    }

    public LiveData<List<DeviceSession>> getOthers() {
        return others;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<Boolean> getLoggingOutAll() {
        return loggingOutAll;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }
}
