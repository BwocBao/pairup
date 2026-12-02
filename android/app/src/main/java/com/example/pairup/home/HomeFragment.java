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
import com.example.pairup.core.ui.AvatarImages;
import com.example.pairup.core.ui.GoalProgressView;
import com.example.pairup.network.ApiModels.AiSession;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.Collections;

/**
 * Tab Trang chủ - Figma 365:2037.
 *
 * <p>Gồm lời chào, thẻ mục tiêu hôm nay (bấm "Sửa" mở màn Mục tiêu hôm nay), dải chủ đề lướt ngang và hai thẻ hành động.</p>
 *
 * <p>Tên, ảnh đại diện, tiến độ hôm nay và các mục tiêu học lấy từ server qua {@link GoalViewModel} (dùng chung với màn Mục tiêu, nên hai màn
 * luôn khớp nhau) và tải lại mỗi khi tab hiện ra. Dải chủ đề và "Tiếp tục buổi trước" lấy từ gia sư AI qua {@link AiHomeViewModel}.</p>
 */
public class HomeFragment extends Fragment {

    private GoalViewModel viewModel;
    private AiHomeViewModel aiViewModel;
    private HomeTopicAdapter topicAdapter;
    private View continueCard;
    private TextView continueSubtitle;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity()).get(GoalViewModel.class);
        aiViewModel = new ViewModelProvider(requireActivity()).get(AiHomeViewModel.class);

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
        topicAdapter = new HomeTopicAdapter(Collections.emptyList(), topic -> {
            Bundle bundle = new Bundle();
            bundle.putString(com.example.pairup.ai.TopicDetailFragment.ARG_TOPIC_ID, topic.getId());
            Navigation.findNavController(view)
                    .navigate(R.id.action_home_to_practice_topic, bundle);
        });
        topics.setAdapter(topicAdapter);
        aiViewModel.getTopics().observe(getViewLifecycleOwner(), list -> topicAdapter.setTopics(list));
        aiViewModel.getMessage().observe(getViewLifecycleOwner(), event -> {
            String text = event == null ? null : event.getContentIfNotHandled();
            if (text != null) {
                Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show();
            }
        });

        view.findViewById(R.id.tv_home_topics_all).setOnClickListener(v ->
                Navigation.findNavController(v).navigate(R.id.action_home_to_topics));

        // Chạm ảnh đại diện ở đầu trang: sang tab Hồ sơ (giống chạm tab Hồ sơ ở thanh dưới).
        avatar.setOnClickListener(v ->
                Navigation.findNavController(v).navigate(R.id.profileFragment));

        view.findViewById(R.id.tv_home_goal_edit).setOnClickListener(v ->
                Navigation.findNavController(v)
                        .navigate(R.id.action_homeFragment_to_todayGoalFragment));
        continueCard = view.findViewById(R.id.card_home_continue);
        continueCard.setOnClickListener(v -> showContinueDialog());

        getParentFragmentManager().setFragmentResultListener(
                ContinuePracticeDialogFragment.REQUEST_KEY, getViewLifecycleOwner(),
                (key, bundle) -> {
                    AiSession session = aiViewModel.currentResumable();
                    if (session == null) {
                        return;
                    }
                    Bundle args = new Bundle();
                    args.putString(com.example.pairup.ai.PracticeFragment.ARG_TOPIC_ID, session.scenarioId);
                    args.putString(com.example.pairup.ai.PracticeFragment.ARG_TOPIC_NAME, session.scenarioTitle);
                    if (bundle.getBoolean(ContinuePracticeDialogFragment.RESULT_RESUME, false)) {
                        args.putString(com.example.pairup.ai.PracticeFragment.ARG_RESUME_SESSION_ID, session.id);
                    }
                    Navigation.findNavController(view)
                            .navigate(R.id.action_home_to_practice_continue, args);
                });

        continueSubtitle = view.findViewById(R.id.tv_home_continue_subtitle);
        aiViewModel.getResumable().observe(getViewLifecycleOwner(), session -> refreshContinueCard());
        refreshContinueCard();
    }

    /** Thẻ "Tiếp tục buổi trước" chỉ hiện khi có buổi để tiếp tục, và ghi đúng chủ đề của buổi đó. */
    private void refreshContinueCard() {
        if (continueCard == null || continueSubtitle == null) {
            return;
        }
        AiSession session = aiViewModel.currentResumable();
        continueCard.setVisibility(session == null ? View.GONE : View.VISIBLE);
        if (session != null) {
            continueSubtitle.setText(session.scenarioTitle == null ? getString(R.string.home_continue_subtitle) : session.scenarioTitle);
        }
    }

    private void showContinueDialog() {
        if (!isAdded()) {
            return;
        }
        AiSession session = aiViewModel.currentResumable();
        if (session == null) {
            return;
        }
        if (getParentFragmentManager().findFragmentByTag(ContinuePracticeDialogFragment.TAG) != null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(ContinuePracticeDialogFragment.ARG_TOPIC_NAME, session.scenarioTitle);
        args.putInt(ContinuePracticeDialogFragment.ARG_TURNS, session.turnCount);
        ContinuePracticeDialogFragment dialog = new ContinuePracticeDialogFragment();
        dialog.setArguments(args);
        dialog.show(getParentFragmentManager(), ContinuePracticeDialogFragment.TAG);
    }

    @Override
    public void onStart() {
        super.onStart();
        // quay lại tab: có thể đã luyện thêm, hoặc đã sang ngày mới
        viewModel.refresh();
        aiViewModel.refresh();
    }

    /** "7/10 phút - Giao tiếp, Công việc"; chưa có mục tiêu học nào thì chỉ hiện "7/10 phút". */
    private void showProgress(@NonNull TextView target, @NonNull GoalSummary summary) {
        String labels = viewModel.goalLabels();
        target.setText(labels.isEmpty()
                ? getString(R.string.home_goal_progress_plain, summary.doneMinutes, summary.goalMinutes)
                : getString(R.string.home_goal_progress, summary.doneMinutes, summary.goalMinutes, labels));
    }
}
