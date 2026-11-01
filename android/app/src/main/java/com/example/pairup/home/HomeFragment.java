package com.example.pairup.home;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.ui.GoalProgressView;

/**
 * Tab Trang chủ - Figma 365:2037.
 *
 * <p>Gồm lời chào, thẻ mục tiêu hôm nay (bấm "Sửa" mở màn Mục tiêu hôm nay),
 * dải chủ đề lướt ngang và hai thẻ hành động. Chủ đề bấm được nhưng chưa gắn
 * hành động; dữ liệu là mẫu, màn hình không gọi mạng.</p>
 */
public class HomeFragment extends Fragment {

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        int practiced = HomeSampleData.PRACTICED_MINUTES;
        int target = HomeSampleData.DAILY_TARGET_MINUTES;

        TextView goalProgress = view.findViewById(R.id.tv_home_goal_progress);
        goalProgress.setText(getString(R.string.home_goal_progress,
                practiced, target, HomeSampleData.GOAL_LABELS));

        GoalProgressView progressView = view.findViewById(R.id.view_home_goal_progress);
        progressView.setProgress(practiced, target);

        RecyclerView topics = view.findViewById(R.id.rv_home_topics);
        topics.setLayoutManager(new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false));
        topics.setAdapter(new HomeTopicAdapter(HomeSampleData.topics(), topic -> {
            // TODO: mở màn luyện tập theo chủ đề khi chốt luồng và có backend.
        }));

        view.findViewById(R.id.tv_home_goal_edit).setOnClickListener(v ->
                Navigation.findNavController(v)
                        .navigate(R.id.action_homeFragment_to_todayGoalFragment));

        view.findViewById(R.id.card_home_continue).setOnClickListener(v -> {
            // TODO: mở lại buổi luyện gần nhất khi có API lịch sử luyện tập.
        });

        view.findViewById(R.id.card_home_rank).setOnClickListener(v -> {
            // TODO: mở màn xếp trình độ khi có backend.
        });
    }
}
