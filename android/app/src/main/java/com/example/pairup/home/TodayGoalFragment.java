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
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.ui.RingProgressView;

import java.util.List;

/**
 * Màn Mục tiêu hôm nay - Figma 299:2085 (Đang đạt), 299:2390 (Chưa đạt),
 * 299:2199 (Đã đạt).
 *
 * <p>Trạng thái được suy ra từ dữ liệu: 0 phút -> Chưa đạt, giữa 0 và mục tiêu ->
 * Đang đạt, đủ mục tiêu -> Đã đạt. Bấm "Đổi" mở sheet chọn mục tiêu mỗi ngày.</p>
 *
 * <p>Trạng thái "Đã đạt" được bổ sung khối "Hôm nay bạn đã luyện" (Figma còn thiếu)
 * để vẫn thấy số phút luyện với gia sư AI và với người. Cả hai thẻ đều bấm được để
 * xổ chi tiết: thẻ AI theo chủ đề, thẻ với người theo từng người (tên, giờ, số phút).</p>
 */
public class TodayGoalFragment extends Fragment {

    /** TODO: xoá công tắc dev (nhấn giữ tiêu đề) trước khi nộp bài. */
    private static final int[] DEV_PRACTICED_MINUTES = {7, 0, 10};

    private FrameLayout contentContainer;
    private int targetMinutes = HomeSampleData.DAILY_TARGET_MINUTES;
    private int practicedMinutes = HomeSampleData.PRACTICED_MINUTES;
    private int devStateIndex;
    private boolean aiDetailExpanded;
    private boolean peopleDetailExpanded;

    public TodayGoalFragment() {
        super(R.layout.fragment_today_goal);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        contentContainer = view.findViewById(R.id.fl_goal_content);

        view.findViewById(R.id.btn_goal_back)
                .setOnClickListener(v -> Navigation.findNavController(v).popBackStack());

        view.findViewById(R.id.tv_goal_change).setOnClickListener(v -> showChangeGoalSheet());

        // TODO: xoá công tắc dev này trước khi nộp bài. Nhấn giữ tiêu đề để lần lượt
        // xem 3 trạng thái Đang đạt -> Chưa đạt -> Đã đạt khi chưa có backend.
        view.findViewById(R.id.tv_goal_title).setOnLongClickListener(v -> {
            devStateIndex = (devStateIndex + 1) % DEV_PRACTICED_MINUTES.length;
            practicedMinutes = DEV_PRACTICED_MINUTES[devStateIndex];
            render();
            Toast.makeText(requireContext(), "Dev: " + stateName(), Toast.LENGTH_SHORT).show();
            return true;
        });

        getParentFragmentManager().setFragmentResultListener(
                ChangeGoalBottomSheetFragment.REQUEST_KEY,
                this,
                (requestKey, result) -> {
                    targetMinutes = result.getInt(
                            ChangeGoalBottomSheetFragment.RESULT_TARGET, targetMinutes);
                    render();
                });

        render();
    }

    private void showChangeGoalSheet() {
        Bundle args = new Bundle();
        args.putInt(ChangeGoalBottomSheetFragment.ARG_TARGET, targetMinutes);
        ChangeGoalBottomSheetFragment sheet = new ChangeGoalBottomSheetFragment();
        sheet.setArguments(args);
        sheet.show(getParentFragmentManager(), ChangeGoalBottomSheetFragment.TAG);
    }

    /** Dựng lại phần nội dung theo trạng thái hiện tại của dữ liệu mẫu. */
    private void render() {
        contentContainer.removeAllViews();

        if (practicedMinutes <= 0) {
            renderNotStarted();
        } else if (practicedMinutes >= targetMinutes) {
            renderAchieved();
        } else {
            renderInProgress();
        }
    }

    private void renderInProgress() {
        View root = inflate(R.layout.view_goal_in_progress);
        bindRing(root, practicedMinutes);
        ((TextView) root.findViewById(R.id.tv_goal_remaining))
                .setText(remainingText());
        bindPracticeCards(root);
    }

    private void renderNotStarted() {
        View root = inflate(R.layout.view_goal_not_started);
        bindRing(root, 0);

        ((TextView) root.findViewById(R.id.tv_goal_warning)).setText(
                getString(R.string.goal_warning, HomeSampleData.STREAK_DAYS));

        RecyclerView recommendations = root.findViewById(R.id.rv_goal_recommendations);
        recommendations.setLayoutManager(new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false));
        recommendations.setAdapter(new HomeTopicAdapter(HomeSampleData.topics(), topic -> {
            // TODO: mở buổi luyện với gia sư AI theo chủ đề được gợi ý.
        }));

        ((TextView) root.findViewById(R.id.tv_goal_people_online)).setText(
                getString(R.string.goal_people_online, HomeSampleData.ONLINE_FRIENDS));

        root.findViewById(R.id.card_goal_people).setOnClickListener(v -> {
            // TODO: mở danh sách bạn luyện đang online khi có backend.
        });
    }

    private void renderAchieved() {
        View root = inflate(R.layout.view_goal_achieved);

        ((TextView) root.findViewById(R.id.tv_goal_achieved_subtitle))
                .setText(achievedSubtitle());

        ((TextView) root.findViewById(R.id.tv_goal_streak_days)).setText(
                getString(R.string.goal_streak_days, HomeSampleData.STREAK_DAYS));
        ((TextView) root.findViewById(R.id.tv_goal_streak_record)).setText(
                getString(R.string.goal_streak_record, HomeSampleData.STREAK_RECORD_DAYS));

        bindPracticeCards(root);
    }

    @NonNull
    private View inflate(int layoutRes) {
        View root = getLayoutInflater().inflate(layoutRes, contentContainer, false);
        contentContainer.addView(root);
        return root;
    }

    private void bindRing(@NonNull View root, int minutes) {
        RingProgressView ring = root.findViewById(R.id.view_goal_ring);
        ring.setProgress(minutes, targetMinutes);
        ((TextView) root.findViewById(R.id.tv_goal_ratio)).setText(
                getString(R.string.goal_progress_value, minutes, targetMinutes));
    }

    /** Số phút còn lại, tô màu cam cho cụm "3 phút" như Figma. */
    @NonNull
    private CharSequence remainingText() {
        String prefix = getString(R.string.goal_remaining_prefix);
        String minutes = getString(R.string.goal_remaining_minutes,
                Math.max(0, targetMinutes - practicedMinutes));
        String suffix = getString(R.string.goal_remaining_suffix, HomeSampleData.STREAK_DAYS);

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
    private CharSequence achievedSubtitle() {
        String prefix = getString(R.string.goal_achieved_prefix);
        String minutes = getString(R.string.goal_achieved_minutes, practicedMinutes);

        SpannableString text = new SpannableString(prefix + minutes);
        text.setSpan(
                new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.white)),
                prefix.length(),
                text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /**
     * Thẻ gia sư AI + thẻ với người. Cả hai bấm để xổ chi tiết: thẻ AI theo chủ đề
     * (chủ đề lấy đúng danh sách "Chủ đề dành cho bạn"), thẻ với người theo từng
     * người đã luyện (chỉ tên và giờ, không kèm chủ đề).
     */
    private void bindPracticeCards(@NonNull View root) {
        TextView aiMinutes = root.findViewById(R.id.tv_goal_ai_minutes);
        if (aiMinutes == null) {
            return;
        }
        aiMinutes.setText(getString(R.string.goal_minutes_value,
                HomeSampleData.aiMinutesTotal()));

        ((TextView) root.findViewById(R.id.tv_goal_ai_session)).setText(
                getString(R.string.goal_last_ai_session,
                        HomeSampleData.LAST_AI_TOPIC, HomeSampleData.LAST_AI_TIME));

        LinearLayout detail = root.findViewById(R.id.layout_goal_ai_detail);
        detail.removeAllViews();
        for (HomeTopic topic : HomeSampleData.topics()) {
            if (topic.getAiMinutes() <= 0) {
                continue;
            }
            View row = getLayoutInflater().inflate(
                    R.layout.item_goal_topic_minutes, detail, false);
            ((TextView) row.findViewById(R.id.tv_goal_topic_name)).setText(topic.getName());
            ((TextView) row.findViewById(R.id.tv_goal_topic_minutes)).setText(
                    getString(R.string.goal_topic_minutes, topic.getAiMinutes()));
            detail.addView(row);
        }

        ImageView chevron = root.findViewById(R.id.iv_goal_ai_chevron);
        root.findViewById(R.id.card_goal_ai).setOnClickListener(v -> {
            aiDetailExpanded = !aiDetailExpanded;
            applyDetail(detail, chevron, aiDetailExpanded, true);
        });
        applyDetail(detail, chevron, aiDetailExpanded, false);

        // Thẻ "Với người": xổ chi tiết từng người đã luyện (tên, giờ, số phút).
        ((TextView) root.findViewById(R.id.tv_goal_people_minutes)).setText(
                getString(R.string.goal_minutes_value, HomeSampleData.peopleMinutesTotal()));

        List<HomeSampleData.PersonSession> sessions = HomeSampleData.peopleSessions();
        if (!sessions.isEmpty()) {
            HomeSampleData.PersonSession latest = sessions.get(0);
            ((TextView) root.findViewById(R.id.tv_goal_people_session)).setText(
                    getString(R.string.goal_people_session, latest.name, latest.time));
        }

        LinearLayout peopleDetail = root.findViewById(R.id.layout_goal_people_detail);
        peopleDetail.removeAllViews();
        for (HomeSampleData.PersonSession session : sessions) {
            View row = getLayoutInflater().inflate(
                    R.layout.item_goal_person_minutes, peopleDetail, false);
            ((TextView) row.findViewById(R.id.tv_goal_person_name)).setText(session.name);
            ((TextView) row.findViewById(R.id.tv_goal_person_time)).setText(session.time);
            ((TextView) row.findViewById(R.id.tv_goal_person_minutes)).setText(
                    getString(R.string.goal_topic_minutes, session.minutes));
            peopleDetail.addView(row);
        }

        ImageView peopleChevron = root.findViewById(R.id.iv_goal_people_chevron);
        root.findViewById(R.id.card_goal_people).setOnClickListener(v -> {
            peopleDetailExpanded = !peopleDetailExpanded;
            applyDetail(peopleDetail, peopleChevron, peopleDetailExpanded, true);
        });
        applyDetail(peopleDetail, peopleChevron, peopleDetailExpanded, false);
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

    @NonNull
    private String stateName() {
        if (practicedMinutes <= 0) {
            return "Chưa đạt";
        }
        return practicedMinutes >= targetMinutes ? "Đã đạt" : "Đang đạt";
    }
}
