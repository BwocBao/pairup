package com.example.pairup.ai;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.core.Event;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AiMemory;

/**
 * Màn "AI nhớ gì về bạn": tải bộ nhớ gia sư ({@code GET /api/ai/memory}) và xóa ({@code DELETE /api/ai/memory}). Xóa thành công thì tải lại để màn trống,
 * lỗi thì giữ nguyên nội dung và báo.
 */
public class AiMemoryViewModel extends AndroidViewModel {

    private final AiRepository repository = new AiRepository();

    private final MutableLiveData<AiMemory> memory = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private boolean deleting;

    public AiMemoryViewModel(@NonNull Application application) {
        super(application);
        refresh();
    }

    /** null cho tới khi tải xong lần đầu. */
    public LiveData<AiMemory> getMemory() {
        return memory;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<Event<String>> getMessage() {
        return message;
    }

    public void refresh() {
        loading.setValue(true);
        repository.memory(new AuthRepository.Callback<AiMemory>() {
            @Override
            public void onSuccess(AiMemory data) {
                loading.setValue(false);
                memory.setValue(data);
            }

            @Override
            public void onError(String errorMessage) {
                loading.setValue(false);
                message.setValue(new Event<>(errorMessage));
            }
        });
    }

    /** Xóa toàn bộ bộ nhớ. Gọi lặp lại khi đang xóa bị bỏ qua. */
    public void delete() {
        if (deleting) {
            return;
        }
        deleting = true;
        repository.deleteMemory(new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                deleting = false;
                message.setValue(new Event<>(getApplication().getString(com.example.pairup.R.string.ai_memory_deleted)));
                refresh();
            }

            @Override
            public void onError(String errorMessage) {
                deleting = false;
                message.setValue(new Event<>(errorMessage));
            }
        });
    }
}
