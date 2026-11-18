package com.example.pairup.home;

import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.ui.RingProgressView;

import java.util.Collections;
import java.util.List;

/**
 * Màn Mục tiêu hôm nay - Figma 299:2085 (Đang đạt), 299:2390 (Chưa đạt), 299:2199 (Đã đạt).
 *
 * <p>Dữ liệu thật từ server qua {@link GoalViewModel} (cùng ViewModel với Trang chủ). Trạng thái lấy NGUYÊN từ server ({@code state}): chưa luyện giây nào
 * thì Chưa đạt, đã luyện nhưng chưa đủ thì Đang đạt, đủ mục tiêu thì Đã đạt. Số phút làm tròn xuống. Bấm "Đổi" mở sheet chọn mục tiêu mỗi ngày:
 * lưu lên server nhưng chỉ có hiệu lực TỪ NGÀY MAI, nên mục tiêu và số liệu của hôm nay không đổi.</p>
 *
 * <p>Trạng thái "Đã đạt" có thêm khối "Hôm nay bạn đã luyện" (Figma còn thiếu) để vẫn thấy số phút luyện với gia sư AI và với người. Cả hai thẻ đều bấm
 * được để xổ chi tiết: thẻ AI theo chủ đề, thẻ với người theo từng người (tên, giờ, thời lượng). Chưa nối: danh sách "bạn luyện đang online" (server chưa
 * có trạng thái online nên thẻ đó bị ẩn). Chủ đề gợi ý lấy từ gia sư AI qua {@link AiHomeViewModel}.</p>
 */
public class TodayGoalFragment extends Fragment {

    private GoalViewModel viewModel;
    private AiHomeViewModel aiViewModel;
    @Nullable
    private HomeTopicAdapter recommendationAdapter;
    private FrameLayout contentContainer;
    @Nullable
    private GoalSummary summary;
    private boolean aiDetailExpanded;
    private boolean peopleDetailExpanded;

    public TodayGoalFragment() {
        super(R.layout.fragment_today_goal);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity()).get(GoalViewModel.class);
        aiViewModel = new ViewModelProvider(requireActivity()).get(AiHomeViewModel.class);
        contentContainer = view.findViewById(R.id.fl_goal_content);

        view.findViewById(R.id.btn_goal_back)
                .setOnClickListener(v -> Navigation.findNavController(v).popBackStack());
        view.findViewById(R.id.tv_goal_change).setOnClickListener(v -> showChangeGoalSheet());

        getParentFragmentManager().setFragmentResultListener(
                ChangeGoalBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, result) -> {
                    int minutes = result.getInt(ChangeGoalBottomSheetFragment.RESULT_TARGET, 0);
                    if (minutes > 0) {
                        viewModel.changeDailyGoal(minutes);
                    }
                });

        viewModel.getSummary().observe(getViewLifecycleOwner(), s -> {
            summary = s;
            render();
        });
        // chủ đề gợi ý tải từ server: cập nhật dải chủ đề đang hiện (nếu có)
        aiViewModel.getTopics().observe(getViewLifecycleOwner(), list -> {
            if (recommendationAdapter != null) {
                recommendationAdapter.setTopics(list);
            }
        });
        viewModel.getMessage().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        // mở màn (hoặc quay lại): có thể vừa luyện xong, hoặc đã sang ngày mới
        viewModel.refresh();
    }

    private void showChangeGoalSheet() {
        GoalSummary current = summary;
        if (current == null) {
            return;
        }
        Bundle args = new Bundle();
        args.putInt(ChangeGoalBottomSheetFragment.ARG_TARGET, current.nextGoalMinutes);
        ChangeGoalBottomSheetFragment sheet = new ChangeGoalBottomSheetFragment();
        sheet.setArguments(args);
        sheet.show(getParentFragmentManager(), ChangeGoalBottomSheetFragment.TAG);
    }

    /** Dựng lại phần nội dung theo trạng thái server báo. */
    private void render() {
        contentContainer.removeAllViews();
        GoalSummary s = summary;
        if (s == null) {
            return;
        }
        switch (s.state) {
            case GoalSummary.ACHIEVED:
                renderAchieved(s);
                break;
            case GoalSummary.IN_PROGRESS:
                renderInProgress(s);
                break;
            default:
                renderNotStarted(s);
                break;
        }
    }

    private void renderInProgress(@NonNull GoalSummary s) {
        View root = inflate(R.layout.view_goal_in_progress);
        bindRing(root, s);
        ((TextView) root.findViewById(R.id.tv_goal_remaining)).setText(remainingText(s));
        bindPracticeCards(root, s);
    }

    private void renderNotStarted(@NonNull GoalSummary s) {
        View root = inflate(R.layout.view_goal_not_started);
        bindRing(root, s);

        // Cảnh báo chỉ hiện khi chuỗi đang có mà hôm nay chưa đạt (sẽ mất lúc 24:00)
        TextView warning = root.findViewById(R.id.tv_goal_warning);
        View warningBox = (View) warning.getParent();
        if (s.streakAtRisk) {
            warning.setText(getString(R.string.goal_warning, s.streakCurrent));
            warningBox.setVisibility(View.VISIBLE);
        } else {
            warningBox.setVisibility(View.GONE);
        }

        RecyclerView recommendations = root.findViewById(R.id.rv_goal_recommendations);
        recommendations.setLayoutManager(new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false));
        List<HomeTopic> current = aiViewModel.getTopics().getValue();
        recommendationAdapter = new HomeTopicAdapter(current == null ? Collections.emptyList() : current, topic -> {
            Bundle bundle = new Bundle();
            bundle.putString(com.example.pairup.ai.TopicDetailFragment.ARG_TOPIC_ID, topic.getId());
            Navigation.findNavController(root)
                    .navigate(R.id.action_goal_to_practice_topic, bundle);
        });
        recommendations.setAdapter(recommendationAdapter);

        // Thẻ "N bạn luyện đang online" chỉ hiện khi có ít nhất một bạn bè đang online với mình (server tính lúc tải màn)
        View peopleCard = root.findViewById(R.id.card_goal_people);
        if (s.onlineFriends > 0) {
            ((TextView) root.findViewById(R.id.tv_goal_people_online)).setText(getString(R.string.goal_people_online, s.onlineFriends));
            peopleCard.setVisibility(View.VISIBLE);
        } else {
            peopleCard.setVisibility(View.GONE);
        }
    }

    private void renderAchieved(@NonNull GoalSummary s) {
        View root = inflate(R.layout.view_goal_achieved);
        ((TextView) root.findViewById(R.id.tv_goal_achieved_subtitle)).setText(achievedSubtitle(s));
        ((TextView) root.findViewById(R.id.tv_goal_streak_days)).setText(
                getString(R.string.goal_streak_days, s.streakCurrent));
        ((TextView) root.findViewById(R.id.tv_goal_streak_record)).setText(
                getString(R.string.goal_streak_record, s.streakBest));
        bindPracticeCards(root, s);
    }

    @NonNull
    private View inflate(int layoutRes) {
        View root = getLayoutInflater().inflate(layoutRes, contentContainer, false);
        contentContainer.addView(root);
        return root;
    }

    private void bindRing(@NonNull View root, @NonNull GoalSummary s) {
        RingProgressView ring = root.findViewById(R.id.view_goal_ring);
        ring.setProgress(s.doneMinutes, s.goalMinutes);
        ((TextView) root.findViewById(R.id.tv_goal_ratio)).setText(
                getString(R.string.goal_progress_value, s.doneMinutes, s.goalMinutes));
    }

    /** Số phút còn lại (làm tròn LÊN để không báo "còn 0 phút" khi chưa đủ), tô màu cam cho cụm "3 phút" như Figma. */
    @NonNull
    private CharSequence remainingText(@NonNull GoalSummary s) {
        long remainingSeconds = Math.max(0, s.goalMinutes * 60L - s.doneSeconds);
        int remainingMinutes = (int) ((remainingSeconds + 59) / 60);
        String prefix = getString(R.string.goal_remaining_prefix);
        String minutes = getString(R.string.goal_remaining_minutes, remainingMinutes);
        // chưa có chuỗi (0 ngày) thì bỏ phần "để giữ chuỗi"
        String suffix = s.streakCurrent > 0 ? getString(R.string.goal_remaining_suffix, s.streakCurrent) : "";

        SpannableString text = new SpannableString(prefix + minutes + suffix);
        text.setSpan(
                new ForegroundColorSpan(ContextCompat.getColor(
                        requireContext(), R.color.goal_remaining_highlight)),
                prefix.length(),
                prefix.length() + minutes.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** "Bạn đã luyện nói 10 phút" - cụm số phút tô trắng. */
    @NonNull
    private CharSequence achievedSubtitle(@NonNull GoalSummary s) {
        String prefix = getString(R.string.goal_achieved_prefix);
        String minutes = getString(R.string.goal_achieved_minutes, s.doneMinutes);

        SpannableString text = new SpannableString(prefix + minutes);
        text.setSpan(
                new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.white)),
                prefix.length(),
                text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /**
     * Thẻ gia sư AI + thẻ với người. Cả hai bấm để xổ chi tiết: thẻ AI theo chủ đề, thẻ với người theo từng người đã luyện (tên, giờ, thời lượng).
     */
    private void bindPracticeCards(@NonNull View root, @NonNull GoalSummary s) {
        TextView aiMinutes = root.findViewById(R.id.tv_goal_ai_minutes);
        if (aiMinutes == null) {
            return;
        }
        aiMinutes.setText(totalLabel(s.aiSeconds));
        TextView aiSession = root.findViewById(R.id.tv_goal_ai_session);
        aiSession.setText(s.lastAiTopic == null
                ? getString(R.string.goal_no_session)
                : getString(R.string.goal_last_ai_session, s.lastAiTopic, s.lastAiTime));

        LinearLayout detail = root.findViewById(R.id.layout_goal_ai_detail);
        detail.removeAllViews();
        for (GoalSummary.TopicRow topic : s.aiTopics) {
            View row = getLayoutInflater().inflate(R.layout.item_goal_topic_minutes, detail, false);
            ((TextView) row.findViewById(R.id.tv_goal_topic_name)).setText(topic.topic);
            ((TextView) row.findViewById(R.id.tv_goal_topic_minutes)).setText(durationLabel(topic.seconds));
            detail.addView(row);
        }

        ImageView chevron = root.findViewById(R.id.iv_goal_ai_chevron);
        root.findViewById(R.id.card_goal_ai).setOnClickListener(v -> {
            aiDetailExpanded = !aiDetailExpanded;
            applyDetail(detail, chevron, aiDetailExpanded, true);
        });
        applyDetail(detail, chevron, aiDetailExpanded, false);

        // Thẻ "Với người": xổ chi tiết từng người đã luyện (tên, giờ, thời lượng).
        ((TextView) root.findViewById(R.id.tv_goal_people_minutes)).setText(totalLabel(s.peopleSeconds));
        TextView peopleSession = root.findViewById(R.id.tv_goal_people_session);
        peopleSession.setText(s.people.isEmpty()
                ? getString(R.string.goal_no_session)
                : getString(R.string.goal_people_session, s.people.get(0).name, s.people.get(0).time));

        LinearLayout peopleDetail = root.findViewById(R.id.layout_goal_people_detail);
        peopleDetail.removeAllViews();
        for (GoalSummary.PersonRow person : s.people) {
            View row = getLayoutInflater().inflate(R.layout.item_goal_person_minutes, peopleDetail, false);
            ((TextView) row.findViewById(R.id.tv_goal_person_name)).setText(person.name);
            ((TextView) row.findViewById(R.id.tv_goal_person_time)).setText(person.time);
            ((TextView) row.findViewById(R.id.tv_goal_person_minutes)).setText(durationLabel(person.seconds));
            peopleDetail.addView(row);
        }

        ImageView peopleChevron = root.findViewById(R.id.iv_goal_people_chevron);
        root.findViewById(R.id.card_goal_people).setOnClickListener(v -> {
            peopleDetailExpanded = !peopleDetailExpanded;
            applyDetail(peopleDetail, peopleChevron, peopleDetailExpanded, true);
        });
        applyDetail(peopleDetail, peopleChevron, peopleDetailExpanded, false);
    }

    /** Tổng ở đầu thẻ: "7′"; dưới một phút thì "45″" (server chỉ tính buổi từ 30 giây). */
    @NonNull
    private String totalLabel(long seconds) {
        long minutes = GoalSummary.minutesOf(seconds);
        if (minutes == 0 && seconds > 0) {
            return getString(R.string.goal_seconds_value, (int) seconds);
        }
        return getString(R.string.goal_minutes_value, (int) minutes);
    }

    /** Thời lượng một dòng chi tiết: "4 phút", hoặc "45 giây" nếu dưới một phút. */
    @NonNull
    private String durationLabel(int seconds) {
        if (seconds < 60) {
            return getString(R.string.goal_topic_seconds, seconds);
        }
        return getString(R.string.goal_topic_minutes, GoalSummary.minutesOf(seconds));
    }

    private void applyDetail(@NonNull LinearLayout detail, @NonNull ImageView chevron,
                             boolean expanded, boolean animate) {
        detail.setVisibility(expanded ? View.VISIBLE : View.GONE);
        float rotation = expanded ? 180f : 0f;
        if (animate) {
            chevron.animate().rotation(rotation).setDuration(150).start();
        } else {
            chevron.setRotation(rotation);
        }
    }
}
