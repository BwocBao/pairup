package com.example.pairup.ai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.home.HomeTopic;

/**
 * Màn chi tiết chủ đề trước khi luyện - Figma 417:2978.
 *
 * <p>Hiện tên chủ đề, độ khó, thời lượng, tình huống và ảnh minh hoạ; nút "Bắt đầu luyện"
 * mở màn luyện nói với gia sư AI.</p>
 */
public class TopicDetailFragment extends Fragment {

    public static final String ARG_TOPIC_ID = "topicId";

    @Nullable
    private PracticeTopic topic;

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
        topic = PracticeTopics.getOrDefault(args == null ? null : args.getString(ARG_TOPIC_ID));

        TextView title = view.findViewById(R.id.tv_topic_title);
        TextView level = view.findViewById(R.id.tv_level);
        TextView minutes = view.findViewById(R.id.tv_minutes);
        TextView scenario = view.findViewById(R.id.tv_scenario);
        ImageView image = view.findViewById(R.id.iv_topic);
        ImageButton close = view.findViewById(R.id.btn_close);
        AppCompatButton start = view.findViewById(R.id.btn_start);

        title.setText(topic.getName());
        level.setText(topic.getLevelLabel());
        level.setBackgroundResource(levelBackground(topic.getLevelLabel()));
        minutes.setText(topic.getMinutesLabel());
        scenario.setText(topic.getScenario());
        image.setImageResource(topic.getImageRes());

        NavController navController = NavHostFragment.findNavController(this);
        close.setOnClickListener(v -> navController.popBackStack());
        start.setOnClickListener(v -> {
            Bundle bundle = new Bundle();
            bundle.putString(ARG_TOPIC_ID, topic.getId());
            navController.navigate(R.id.action_practiceTopic_to_practice, bundle);
        });
    }

    private static int levelBackground(@NonNull String levelLabel) {
        if ("MEDIUM".equals(levelLabel)) {
            return R.drawable.bg_home_level_medium;
        }
        if ("HARD".equals(levelLabel)) {
            return R.drawable.bg_home_level_hard;
        }
        return R.drawable.bg_home_level_easy;
    }
}
