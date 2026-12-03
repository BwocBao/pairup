package com.example.pairup.home;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.ai.AiScenarios;
import com.example.pairup.ai.ResumeCandidate;
import com.example.pairup.core.Event;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.network.ApiModels.AiScenario;
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiSessionPage;

import java.util.Collections;
import java.util.List;

/**
 * Phần gia sư AI của Trang chủ và màn Mục tiêu (dùng chung MỘT ViewModel gắn với Activity): "Chủ đề dành cho bạn" (server gợi ý theo trình độ và
 * mục tiêu học) và "Tiếp tục buổi trước" (buổi gần nhất có lượt nói mà chưa được tiếp tục). Tải lại ở {@link #refresh()}; lỗi mạng chỉ báo MỘT lần
 * cho tới khi tải lại được, để vào ra Trang chủ không bị toast liên tục.
 */
public class AiHomeViewModel extends AndroidViewModel {

    private final AiRepository repository = new AiRepository();

    private final MutableLiveData<List<HomeTopic>> topics = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<HomeTopic>> catalogTopics = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<AiSession> resumable = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();

    private boolean errorShown;
    private boolean catalogLoaded;
    private int topicsSeq;
    private int catalogSeq;
    private int sessionsSeq;

    public AiHomeViewModel(@NonNull Application application) {
        super(application);
        refresh();
    }

    public LiveData<List<HomeTopic>> getTopics() {
        return topics;
    }

    /**
     * Toàn bộ danh mục chủ đề (mọi mức khó), chỉ tải khi màn Mục tiêu hôm nay cần chia 3 hàng
     * Easy / Medium / Hard. Danh sách gợi ý chỉ có 10 chủ đề và có thể thiếu hẳn một mức khó,
     * nên màn Mục tiêu dùng thêm danh mục đầy đủ để hàng nào cũng có chủ đề.
     */
    public LiveData<List<HomeTopic>> getCatalogTopics() {
        return catalogTopics;
    }

    /** Tải danh mục đầy đủ một lần; lỗi mạng thì im lặng và cho phép thử lại lần mở sau. */
    public void loadCatalog() {
        if (catalogLoaded) {
            return;
        }
        catalogLoaded = true;
        final int request = ++catalogSeq;
        repository.searchScenarios(null, null, new AuthRepository.Callback<List<AiScenario>>() {
            @Override
            public void onSuccess(List<AiScenario> data) {
                if (request != catalogSeq) {
                    return;
                }
                AiScenarios.remember(data);
                catalogTopics.setValue(AiScenarios.toHomeTopics(data));
            }

            @Override
            public void onError(String errorMessage) {
                if (request == catalogSeq) {
                    catalogLoaded = false;
                }
            }
        });
    }

    /** Buổi để tiếp tục; null nếu không có (thẻ "Tiếp tục buổi trước" ẩn). */
    public LiveData<AiSession> getResumable() {
        return resumable;
    }

    public LiveData<Event<String>> getMessage() {
        return message;
    }

    @Nullable
    public AiSession currentResumable() {
        return resumable.getValue();
    }

    public void refresh() {
        final int topicsRequest = ++topicsSeq;
        repository.recommendedScenarios(new AuthRepository.Callback<List<AiScenario>>() {
            @Override
            public void onSuccess(List<AiScenario> data) {
                if (topicsRequest != topicsSeq) {
                    return;
                }
                errorShown = false;
                AiScenarios.remember(data);
                topics.setValue(AiScenarios.toHomeTopics(data));
            }

            @Override
            public void onError(String errorMessage) {
                if (topicsRequest == topicsSeq && !errorShown) {
                    errorShown = true;
                    message.setValue(new Event<>(errorMessage));
                }
            }
        });
        final int sessionsRequest = ++sessionsSeq;
        repository.sessions(null, 10, new AuthRepository.Callback<AiSessionPage>() {
            @Override
            public void onSuccess(AiSessionPage data) {
                if (sessionsRequest == sessionsSeq) {
                    resumable.setValue(ResumeCandidate.pick(data == null ? null : data.items));
                }
            }

            @Override
            public void onError(String errorMessage) {
                // giữ nguyên thẻ cũ; lỗi mạng đã được báo ở danh sách chủ đề
            }
        });
    }
}
