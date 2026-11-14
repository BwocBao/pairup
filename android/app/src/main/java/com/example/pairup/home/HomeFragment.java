package com.example.pairup.home;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.ai.ContinuePracticeDialogFragment;
import com.example.pairup.ai.LevelTestIntroSheet;
import com.example.pairup.ai.PracticeDraft;
import com.example.pairup.ai.PracticeDraftStore;
import com.example.pairup.core.ui.AvatarImages;
import com.example.pairup.core.ui.GoalProgressView;
import com.google.android.material.imageview.ShapeableImageView;

/**
 * Tab Trang chủ - Figma 365:2037.
 *
 * <p>Gồm lời chào, thẻ mục tiêu hôm nay (bấm "Sửa" mở màn Mục tiêu hôm nay), dải chủ đề lướt ngang và hai thẻ hành động.</p>
 *
 * <p>Tên, ảnh đại diện, tiến độ hôm nay và các mục tiêu học lấy từ server qua {@link GoalViewModel} (dùng chung với màn Mục tiêu, nên hai màn
 * luôn khớp nhau) và tải lại mỗi khi tab hiện ra. Dải chủ đề, "Tiếp tục buổi trước" và "Xếp trình độ" vẫn là dữ liệu mẫu chờ Module 4 (gia sư AI)
 * và Module 6 (tiến bộ).</p>
 */
public class HomeFragment extends Fragment {

    private GoalViewModel viewModel;
    private TextView continueSubtitle;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity()).get(GoalViewModel.class);

        TextView goalProgress = view.findViewById(R.id.tv_home_goal_progress);
        GoalProgressView progressView = view.findViewById(R.id.view_home_goal_progress);
        TextView name = view.findViewById(R.id.tv_home_group_name);
        ShapeableImageView avatar = view.findViewById(R.id.iv_home_avatar);

        // Chưa tải xong thì để trống, tránh nháy số liệu giả rồi mới đổi sang số thật
        goalProgress.setText("");
        progressView.setProgress(0, 1);

        viewModel.getSummary().observe(getViewLifecycleOwner(), summary -> {
            if (summary == null) {
                return;
            }
            progressView.setProgress(summary.doneMinutes, summary.goalMinutes);
            showProgress(goalProgress, summary);
        });
        viewModel.getProfile().observe(getViewLifecycleOwner(), user -> {
            if (user == null) {
                return;
            }
            name.setText(user.displayName);
            AvatarImages.bind(avatar, user.avatarUrl, user.displayName);
            if (viewModel.getSummary().getValue() != null) {
                showProgress(goalProgress, viewModel.getSummary().getValue());
            }
        });
        viewModel.getMessage().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });

        RecyclerView topics = view.findViewById(R.id.rv_home_topics);
        topics.setLayoutManager(new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false));
        topics.setAdapter(new HomeTopicAdapter(HomeSampleData.topics(), topic -> {
            Bundle bundle = new Bundle();
            bundle.putString(com.example.pairup.ai.TopicDetailFragment.ARG_TOPIC_ID,
                    com.example.pairup.ai.PracticeTopics.slug(topic.getName()));
            Navigation.findNavController(view)
                    .navigate(R.id.action_home_to_practice_topic, bundle);
        }));

        view.findViewById(R.id.tv_home_goal_edit).setOnClickListener(v ->
                Navigation.findNavController(v)
                        .navigate(R.id.action_homeFragment_to_todayGoalFragment));
        view.findViewById(R.id.card_home_continue).setOnClickListener(v -> showContinueDialog());
        view.findViewById(R.id.card_home_rank).setOnClickListener(v -> {
            // Bottom sheet giới thiệu (Figma 412:2718); "Bắt đầu kiểm tra" sẽ mở bài test.
            if (getParentFragmentManager().findFragmentByTag(LevelTestIntroSheet.TAG) == null) {
                new LevelTestIntroSheet().show(
                        getParentFragmentManager(), LevelTestIntroSheet.TAG);
            }
        });

        getParentFragmentManager().setFragmentResultListener(
                LevelTestIntroSheet.REQUEST_KEY, getViewLifecycleOwner(), (key, bundle) -> {
                    if (bundle.getBoolean(LevelTestIntroSheet.RESULT_START, false)) {
                        startLevelTest(view);
                    }
                });

        getParentFragmentManager().setFragmentResultListener(
                ContinuePracticeDialogFragment.REQUEST_KEY, getViewLifecycleOwner(),
                (key, bundle) -> {
                    PracticeDraft draft = PracticeDraftStore.get();
                    if (draft == null) {
                        return;
                    }
                    Bundle args = new Bundle();
                    args.putString(com.example.pairup.ai.PracticeFragment.ARG_TOPIC_ID,
                            draft.getTopicId());
                    args.putBoolean(com.example.pairup.ai.PracticeFragment.ARG_RESUME,
                            bundle.getBoolean(ContinuePracticeDialogFragment.RESULT_RESUME, false));
                    Navigation.findNavController(view)
                            .navigate(R.id.action_home_to_practice_continue, args);
                });

        continueSubtitle = view.findViewById(R.id.tv_home_continue_subtitle);
        refreshContinueCard();
    }

    /** Thẻ "Tiếp tục buổi trước" luôn hiện đúng chủ đề của buổi bị bỏ dở. */
    private void refreshContinueCard() {
        if (continueSubtitle == null) {
            return;
        }
        PracticeDraft draft = PracticeDraftStore.get();
        continueSubtitle.setText(draft == null
                ? getString(R.string.home_continue_subtitle)
                : draft.getTopicName());
    }

    private void showContinueDialog() {
        if (!isAdded()) {
            return;
        }
        if (getParentFragmentManager().findFragmentByTag(ContinuePracticeDialogFragment.TAG) != null) {
            return;
        }
        PracticeDraft draft = PracticeDraftStore.getOrDefault();
        Bundle args = new Bundle();
        args.putString(ContinuePracticeDialogFragment.ARG_TOPIC_NAME, draft.getTopicName());
        args.putInt(ContinuePracticeDialogFragment.ARG_PERCENT, draft.getProgressPercent());
        ContinuePracticeDialogFragment dialog = new ContinuePracticeDialogFragment();
        dialog.setArguments(args);
        dialog.show(getParentFragmentManager(), ContinuePracticeDialogFragment.TAG);
    }

    /** Mở bài kiểm tra trình độ dùng chung màn hội thoại với chế độ level_test. */
    private void startLevelTest(@NonNull View view) {
        Bundle bundle = new Bundle();
        bundle.putString(com.example.pairup.ai.PracticeFragment.ARG_MODE,
                com.example.pairup.ai.PracticeFragment.MODE_LEVEL_TEST);
        Navigation.findNavController(view).navigate(R.id.action_home_to_level_test, bundle);
    }

    @Override
    public void onStart() {
        super.onStart();
        // quay lại tab: có thể đã luyện thêm, hoặc đã sang ngày mới
        viewModel.refresh();
        refreshContinueCard();
    }

    /** "7/10 phút - Giao tiếp, Công việc"; chưa có mục tiêu học nào thì chỉ hiện "7/10 phút". */
    private void showProgress(@NonNull TextView target, @NonNull GoalSummary summary) {
        String labels = viewModel.goalLabels();
        target.setText(labels.isEmpty()
                ? getString(R.string.home_goal_progress_plain, summary.doneMinutes, summary.goalMinutes)
                : getString(R.string.home_goal_progress, summary.doneMinutes, summary.goalMinutes, labels));
    }
}
