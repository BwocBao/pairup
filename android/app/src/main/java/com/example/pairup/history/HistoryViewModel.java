package com.example.pairup.history;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ProgressRepository;
import com.example.pairup.network.ApiModels.MatchHistoryItem;
import com.example.pairup.network.ApiModels.MatchHistoryPage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lịch sử các buổi luyện với người ({@code GET /api/history/matches}), tải TỪNG TRANG khi người dùng cuộn tới cuối. Trang sau xin theo {@code startedAt} của buổi cuối trang trước
 * (phân trang theo mốc thời gian nên buổi mới kết thúc trong lúc đang cuộn không làm trùng hay sót dòng).
 *
 * <p>Một lúc chỉ một lời gọi chạy; {@link #refresh()} bỏ trang đang tải dở (số thứ tự {@code generation}) để câu trả lời cũ không chen vào danh sách mới.
 * Lỗi mạng giữ nguyên danh sách đã có và cho thử lại bằng cách cuộn tiếp.</p>
 */
public class HistoryViewModel extends AndroidViewModel {

    /** Số buổi mỗi trang (server cho 1 đến 50). */
    static final int PAGE_SIZE = 20;

    private final ProgressRepository repository = new ProgressRepository();

    private final MutableLiveData<List<MatchHistoryItem>> items = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> hasMore = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> loadedOnce = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    private int generation;

    public HistoryViewModel(@NonNull Application application) {
        super(application);
        refresh();
    }

    /** Các buổi đã tải, mới nhất trước. */
    public LiveData<List<MatchHistoryItem>> getItems() {
        return items;
    }

    /** Còn buổi cũ hơn chưa tải (để ô thống kê ghi dấu +). */
    public LiveData<Boolean> getHasMore() {
        return hasMore;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    /** true sau khi trang đầu tiên đã trả về (thành công): để phân biệt "đang tải" với "trống thật". */
    public LiveData<Boolean> getLoadedOnce() {
        return loadedOnce;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }

    /** Tải lại từ trang đầu (mở màn, hoặc vừa có buổi mới kết thúc). */
    /**
     * Tải lại từ đầu. Tăng {@code generation} để BỎ các kết quả của những lần tải cũ còn đang bay (nếu về muộn sẽ không đè lên danh sách mới).
     */
    public void refresh() {
        generation++;
        loading.setValue(false);
        loadPage(null);
    }

    /** Tải trang tiếp theo; không làm gì nếu đang tải hoặc đã hết. */
    public void loadMore() {
        List<MatchHistoryItem> current = items.getValue();
        if (current == null || current.isEmpty() || !Boolean.TRUE.equals(hasMore.getValue())) {
            return;
        }
        loadPage(current.get(current.size() - 1).startedAt);
    }

    /**
     * Tải một trang. {@code before} = null là trang đầu (thay danh sách); khác null là trang kế tiếp (nối thêm). Phân trang theo MỐC thời gian ({@code startedAt}
     * của buổi cuối trang trước), không theo số trang, nên buổi mới xuất hiện giữa chừng không làm trùng hay sót dòng. Đang tải thì bỏ qua lần gọi thêm.
     */
    private void loadPage(String before) {
        if (Boolean.TRUE.equals(loading.getValue())) {
            return;
        }
        int gen = generation;
        loading.setValue(true);
        repository.matchHistory(before, PAGE_SIZE, new AuthRepository.Callback<MatchHistoryPage>() {
            @Override
            public void onSuccess(MatchHistoryPage page) {
                if (gen != generation) {
                    return;
                }
                loading.setValue(false);
                List<MatchHistoryItem> merged = before == null ? new ArrayList<>() : new ArrayList<>(items.getValue());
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
