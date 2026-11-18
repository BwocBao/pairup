package com.example.pairup.history;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.core.Event;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiSessionPage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lịch sử các buổi với gia sư AI ({@code GET /api/ai/sessions}), tải TỪNG TRANG khi cuộn tới cuối; trang sau xin theo {@code startedAt} của buổi cuối trang trước.
 * Cùng cách làm với {@link HistoryViewModel}: một lúc chỉ một lời gọi, {@link #refresh()} bỏ trang đang tải dở, lỗi mạng giữ nguyên danh sách đã có.
 */
public class AiHistoryViewModel extends AndroidViewModel {

    static final int PAGE_SIZE = 20;

    private final AiRepository repository = new AiRepository();

    private final MutableLiveData<List<AiSession>> items = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> hasMore = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loadedOnce = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    private int generation;

    public AiHistoryViewModel(@NonNull Application application) {
        super(application);
        refresh();
    }

    public LiveData<List<AiSession>> getItems() {
        return items;
    }

    public LiveData<Boolean> getHasMore() {
        return hasMore;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<Boolean> getLoadedOnce() {
        return loadedOnce;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }

    /** Tải lại từ đầu; kết quả của các lần tải cũ còn đang bay bị bỏ. */
    public void refresh() {
        generation++;
        loading.setValue(false);
        loadPage(null);
    }

    public void loadMore() {
        List<AiSession> current = items.getValue();
        if (current == null || current.isEmpty() || !Boolean.TRUE.equals(hasMore.getValue())) {
            return;
        }
        loadPage(current.get(current.size() - 1).startedAt);
    }

    private void loadPage(String before) {
        if (Boolean.TRUE.equals(loading.getValue())) {
            return;
        }
        final int gen = generation;
        loading.setValue(true);
        repository.sessions(before, PAGE_SIZE, new AuthRepository.Callback<AiSessionPage>() {
            @Override
            public void onSuccess(AiSessionPage page) {
                if (gen != generation) {
                    return;
                }
                loading.setValue(false);
                List<AiSession> merged = before == null ? new ArrayList<>() : new ArrayList<>(items.getValue());
                if (page.items != null) {
                    merged.addAll(page.items);
                }
                items.setValue(merged);
                hasMore.setValue(page.hasMore);
                loadedOnce.setValue(true);
            }

            @Override
            public void onError(String message) {
                if (gen != generation) {
                    return;
                }
                loading.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
    }
}
