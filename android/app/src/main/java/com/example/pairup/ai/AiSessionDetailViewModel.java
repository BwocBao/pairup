package com.example.pairup.ai;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.core.Event;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AiSessionDetail;

/**
 * Xem lại một buổi với gia sư AI: tải chi tiết ({@code GET /api/ai/sessions/{id}}) và xóa buổi ({@code DELETE}). Xóa buổi đang chạy bị server từ chối
 * (409 SESSION_ACTIVE): giữ nguyên màn và báo lý do.
 */
public class AiSessionDetailViewModel extends AndroidViewModel {

    private final AiRepository repository = new AiRepository();

    private final MutableLiveData<AiSessionDetail> detail = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> deleted = new MutableLiveData<>();
    private String sessionId;
    private boolean deleting;

    public AiSessionDetailViewModel(@NonNull Application application) {
        super(application);
    }

    /** Gọi một lần khi mở màn; gọi lại (xoay màn hình) không tải lại. */
    public void init(@NonNull String id) {
        if (sessionId != null) {
            return;
        }
        sessionId = id;
        refresh();
    }

    public LiveData<AiSessionDetail> getDetail() {
        return detail;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<Event<String>> getMessage() {
        return message;
    }

    /** Đã xóa xong: màn nên đóng. */
    public LiveData<Event<Boolean>> getDeleted() {
        return deleted;
    }

    public void refresh() {
        if (sessionId == null) {
            return;
        }
        loading.setValue(true);
        repository.sessionDetail(sessionId, new AuthRepository.Callback<AiSessionDetail>() {
            @Override
            public void onSuccess(AiSessionDetail data) {
                loading.setValue(false);
                detail.setValue(data);
            }

            @Override
            public void onError(String errorMessage) {
                loading.setValue(false);
                message.setValue(new Event<>(errorMessage));
            }
        });
    }

    public void delete() {
        if (sessionId == null || deleting) {
            return;
        }
        deleting = true;
        repository.deleteSession(sessionId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                deleting = false;
                deleted.setValue(new Event<>(true));
            }

            @Override
            public void onError(String errorMessage) {
                deleting = false;
                message.setValue(new Event<>(errorMessage));
            }
        });
    }
}
