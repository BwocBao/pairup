package com.example.pairup.progress;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ProgressRepository;
import com.example.pairup.network.ApiModels.LevelHistory;
import com.example.pairup.network.ApiModels.ProgressResponse;

/**
 * Dữ liệu cho màn Tiến bộ (và ô "TUẦN NÀY" của màn Hồ sơ): MỘT lời gọi {@code GET /api/progress?days=90}, đủ cho ba tab (tuần, tháng, tất cả: tuần và tháng
 * lấy từ ngày cuối của biểu đồ, tất cả dùng tổng và biểu đồ cả 90 ngày), cộng hành trình trình độ. Lỗi mạng giữ nguyên dữ liệu cũ đang hiện, chỉ báo một dòng.
 * Mỗi lần {@link #refresh()} ghi số thứ tự để câu trả lời đến muộn không đè lên kết quả mới hơn.
 */
public class ProgressViewModel extends AndroidViewModel {

    /** Số ngày xin server: 90 là tối đa, đủ cho tab "Tất cả" và để so tuần này với tuần trước. */
    public static final int CHART_DAYS = 90;

    private final ProgressRepository repository = new ProgressRepository();

    private final MutableLiveData<ProgressResponse> progress = new MutableLiveData<>();
    private final MutableLiveData<LevelHistory> levelHistory = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    private int requestSeq;

    public ProgressViewModel(@NonNull Application application) {
        super(application);
        refresh();
    }

    /** null cho tới khi tải xong lần đầu. */
    public LiveData<ProgressResponse> getProgress() {
        return progress;
    }

    /** Giá trị null cho tới khi tải xong lần đầu (hoặc khi tải hành trình trình độ lỗi: phần đó chỉ là phụ). */
    public LiveData<LevelHistory> getLevelHistory() {
        return levelHistory;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    /** Lỗi tải (mạng, hết phiên...): câu tiếng Việt để hiện một lần. */
    public LiveData<Event<String>> getError() {
        return error;
    }

    /** Tải lại từ server; gọi mỗi khi màn hiện lại. */
    public void refresh() {
        int seq = ++requestSeq;
        loading.setValue(true);
        repository.progress(CHART_DAYS, new AuthRepository.Callback<ProgressResponse>() {
            @Override
            public void onSuccess(ProgressResponse data) {
                if (seq != requestSeq) {
                    return;
                }
                loading.setValue(false);
                progress.setValue(data);
            }

            @Override
            public void onError(String message) {
                if (seq != requestSeq) {
                    return;
                }
                loading.setValue(false);
                error.setValue(new Event<>(message));
            }
        });
        repository.levelHistory(new AuthRepository.Callback<LevelHistory>() {
            @Override
            public void onSuccess(LevelHistory data) {
                if (seq == requestSeq) {
                    levelHistory.setValue(data);
                }
            }

            @Override
            public void onError(String message) {
                // phần phụ: không báo lỗi riêng, thẻ trình độ vẫn hiện từ /api/progress
            }
        });
    }
}
