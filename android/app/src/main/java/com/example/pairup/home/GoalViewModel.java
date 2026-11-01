package com.example.pairup.home;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.pairup.R;
import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.GoalRepository;
import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.User;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Mục tiêu hôm nay cho cả Trang chủ và màn Mục tiêu (dùng chung MỘT ViewModel gắn với Activity, nên hai màn luôn thấy cùng số liệu).
 *
 * <p>Gộp hai nguồn: {@code GET /api/goals/today} (tiến độ, chuỗi, các buổi đã luyện) và hồ sơ ({@code GET /api/users/me}: tên, ảnh, các mục tiêu học,
 * mục tiêu mỗi ngày đang đặt). Hai lời gọi chạy song song; {@link #getSummary()} chỉ có giá trị khi đã có dữ liệu hôm nay. Mỗi lần
 * {@link #refresh()} ghi số thứ tự để câu trả lời đến muộn không đè lên kết quả mới hơn.</p>
 *
 * <p>Đổi mục tiêu ({@link #changeDailyGoal}): server áp dụng TỪ NGÀY MAI, mục tiêu của hôm nay giữ nguyên, nên sau khi đổi chỉ {@code nextGoalMinutes} thay đổi.</p>
 */
public class GoalViewModel extends AndroidViewModel {

    private static final String[] GOAL_CODES = {"DAILY", "TRAVEL", "WORK", "EXAM", "FUN"};
    private static final int[] GOAL_LABELS = {
            R.string.register_goal_daily, R.string.register_goal_travel, R.string.register_goal_work,
            R.string.register_goal_exam, R.string.register_goal_entertainment};

    private final GoalRepository repository = new GoalRepository();

    private final MutableLiveData<GoalSummary> summary = new MutableLiveData<>();
    private final MutableLiveData<User> profile = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();

    @Nullable
    private GoalToday lastToday;
    private int requestSeq;

    public GoalViewModel(@NonNull Application application) {
        super(application);
        refresh();
    }

    /** null cho tới khi tải xong lần đầu. */
    public LiveData<GoalSummary> getSummary() {
        return summary;
    }

    /** Hồ sơ (tên, ảnh, mục tiêu học); null cho tới khi tải xong. */
    public LiveData<User> getProfile() {
        return profile;
    }

    /** Thông báo một lần cho người dùng (lỗi mạng, đã đổi mục tiêu). */
    public LiveData<Event<String>> getMessage() {
        return message;
    }

    /** Tải lại từ server: gọi mỗi khi một màn hiện lại (ngày mới, buổi luyện vừa kết thúc ở nơi khác). */
    public void refresh() {
        int seq = ++requestSeq;
        repository.today(new AuthRepository.Callback<GoalToday>() {
            @Override
            public void onSuccess(GoalToday data) {
                if (seq == requestSeq) {
                    lastToday = data;
                    publish();
                }
            }

            @Override
            public void onError(String error) {
                if (seq == requestSeq) {
                    message.setValue(new Event<>(error));
                }
            }
        });
        repository.profile(new AuthRepository.Callback<User>() {
            @Override
            public void onSuccess(User data) {
                if (seq == requestSeq) {
                    profile.setValue(data);
                    publish();
                }
            }

            @Override
            public void onError(String error) {
                // không có hồ sơ thì vẫn hiện được mục tiêu hôm nay; lỗi đã được báo ở lời gọi kia
            }
        });
    }

    /** Đổi mục tiêu mỗi ngày (5, 10, 15 hoặc 30 phút). Thành công thì báo "áp dụng từ ngày mai" và cập nhật mục tiêu sắp tới. */
    public void changeDailyGoal(int minutes) {
        repository.changeDailyGoal(minutes, new AuthRepository.Callback<User>() {
            @Override
            public void onSuccess(User data) {
                profile.setValue(data);
                publish();
                message.setValue(new Event<>(getApplication().getString(R.string.goal_change_done, data.dailyGoalMinutes)));
            }

            @Override
            public void onError(String error) {
                message.setValue(new Event<>(error));
            }
        });
    }

    /** Các mục tiêu học của người dùng ghép thành một dòng, ví dụ "Giao tiếp hằng ngày, Công việc"; rỗng nếu chưa có. */
    @NonNull
    public String goalLabels() {
        User user = profile.getValue();
        if (user == null || user.goals == null) {
            return "";
        }
        List<String> labels = new ArrayList<>();
        for (String code : user.goals) {
            for (int i = 0; i < GOAL_CODES.length; i++) {
                if (GOAL_CODES[i].equals(code)) {
                    labels.add(getApplication().getString(GOAL_LABELS[i]));
                }
            }
        }
        return String.join(", ", labels);
    }

    private void publish() {
        if (lastToday == null) {
            return;
        }
        User user = profile.getValue();
        summary.setValue(GoalSummary.from(lastToday, user == null ? 0 : user.dailyGoalMinutes, ZoneId.systemDefault()));
    }
}
