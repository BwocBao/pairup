package com.example.pairup.ai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Toast;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.home.HomeTopic;
import com.example.pairup.network.ApiModels.AiScenario;

import java.util.List;

/**
 * Màn chi tiết chủ đề trước khi luyện - Figma 417:2978.
 *
 * <p>Hiện tên chủ đề, độ khó, thời lượng, mục tiêu luyện và ảnh minh hoạ; nút "Bắt đầu luyện" mở màn luyện nói với gia sư AI. Chủ đề lấy từ bộ nhớ
 * đệm {@link AiScenarios} (đã tải ở Trang chủ); chưa có thì tải lại danh sách chủ đề từ server.</p>
 */
public class TopicDetailFragment extends Fragment {

    public static final String ARG_TOPIC_ID = "topicId";

    private View startButton;
    private String topicId;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_practice_topic, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        topicId = args == null ? null : args.getString(ARG_TOPIC_ID);

        ImageButton close = view.findViewById(R.id.btn_close);
        AppCompatButton start = view.findViewById(R.id.btn_start);
        startButton = start;

        NavController navController = NavHostFragment.findNavController(this);
        close.setOnClickListener(v -> navController.popBackStack());
        start.setOnClickListener(v -> {
            if (topicId == null) {
                return;
            }
            Bundle bundle = new Bundle();
            bundle.putString(PracticeFragment.ARG_TOPIC_ID, topicId);
            navController.navigate(R.id.action_practiceTopic_to_practice, bundle);
        });

        AiScenario scenario = AiScenarios.find(topicId);
        if (scenario != null) {
            bind(view, scenario);
            return;
        }
        // chưa có trong bộ nhớ đệm (mở thẳng từ nơi khác): chờ tải xong mới cho bắt đầu
        start.setEnabled(false);
        new AiRepository().searchScenarios(null, null, new AuthRepository.Callback<List<AiScenario>>() {
            @Override
            public void onSuccess(List<AiScenario> data) {
                AiScenarios.remember(data);
                AiScenario found = AiScenarios.find(topicId);
                if (!isAdded() || getView() == null) {
                    return;
                }
                if (found == null) {
                    Toast.makeText(requireContext(), R.string.practice_topic_missing, Toast.LENGTH_SHORT).show();
                    navController.popBackStack();
                    return;
                }
                bind(getView(), found);
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) {
                    return;
                }
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                navController.popBackStack();
            }
        });
    }

    private void bind(@NonNull View view, @NonNull AiScenario scenario) {
        HomeTopic topic = AiScenarios.toHomeTopic(scenario);
        TextView title = view.findViewById(R.id.tv_topic_title);
        TextView level = view.findViewById(R.id.tv_level);
        TextView minutes = view.findViewById(R.id.tv_minutes);
        TextView description = view.findViewById(R.id.tv_scenario);
        ImageView image = view.findViewById(R.id.iv_topic);

        title.setText(topic.getName());
        level.setText(topic.getLevel().name());
        level.setBackgroundResource(levelBackground(topic.getLevel()));
        minutes.setText(topic.getMinutesLabel());
        description.setText(scenario.learnerGoal == null ? "" : scenario.learnerGoal);
        image.setImageResource(topic.getImageRes());
        startButton.setEnabled(true);
    }

    private static int levelBackground(@NonNull HomeTopic.Level level) {
        switch (level) {
            case MEDIUM:
                return R.drawable.bg_home_level_medium;
            case HARD:
                return R.drawable.bg_home_level_hard;
            case EASY:
            default:
                return R.drawable.bg_home_level_easy;
        }
    }
}
