package com.example.pairup.progress;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.history.HistoryRows;
import com.example.pairup.network.ApiModels.LevelCondition;
import com.example.pairup.network.ApiModels.LevelHistory;
import com.example.pairup.network.ApiModels.LevelHistoryEntry;
import com.example.pairup.network.ApiModels.LevelProgress;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.network.ApiModels.ProgressSkills;
import com.example.pairup.progress.ProgressStats.Bar;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/**
 * Màn Tiến bộ (Figma 287:1110, 287:1363, 299:1486): ba tab Tuần / Tháng / Tất cả cùng đọc MỘT kết quả {@code GET /api/progress?days=90}
 * (xem {@link ProgressViewModel}). Số liệu thật từ server; chỗ nào cần gia sư AI chấm (từ mới, điểm trung bình, kỹ năng) hiện "sắp có" chứ không bịa số.
 *
 * <p>Tổng phút của tab Tuần và Tháng là TỔNG CÁC CỘT đang vẽ (7 hoặc 30 ngày gần nhất, tính tới hôm nay), nên số trên đầu luôn khớp biểu đồ bên dưới.
 * Tab Tất cả dùng tổng từ trước tới nay của server, biểu đồ gộp theo tuần.</p>
 */
public class ProgressFragment extends Fragment {

    private enum Tab { WEEK, MONTH, ALL }

    private Tab tab = Tab.WEEK;
    private ProgressViewModel viewModel;

    private View tabWeek;
    private View tabMonth;
    private View tabAll;
    private TextView tvTotal;
    private TextView tvTotalLabel;
    private TextView tvChange;
    private BarChartView chart;
    private TextView tvChartEmpty;
    private TextView tvTile1Value;
    private TextView tvTile1Label;
    private TextView tvTile2Value;
    private TextView tvTile3Value;
    private TextView tvLevelTitle;
    private ProgressBar pbLevel;
    private View rowLevelMinutes;
    private View rowLevelStreak;
    private View rowLevelSessions;
    private View rowLevelScore;
    private TextView tvLevelEligible;
    private View tvJourneyTitle;
    private TextView tvJourney;
    private LinearLayout llSkills;
    private TextView tvSkillsNote;

    public ProgressFragment() {
        super(R.layout.fragment_progress);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tabWeek = view.findViewById(R.id.tab_week);
        tabMonth = view.findViewById(R.id.tab_month);
        tabAll = view.findViewById(R.id.tab_all);
        tvTotal = view.findViewById(R.id.tv_total);
        tvTotalLabel = view.findViewById(R.id.tv_total_label);
        tvChange = view.findViewById(R.id.tv_change);
        chart = view.findViewById(R.id.chart);
        tvChartEmpty = view.findViewById(R.id.tv_chart_empty);
        tvTile1Value = view.findViewById(R.id.tv_tile1_value);
        tvTile1Label = view.findViewById(R.id.tv_tile1_label);
        tvTile2Value = view.findViewById(R.id.tv_tile2_value);
        tvTile3Value = view.findViewById(R.id.tv_tile3_value);
        tvLevelTitle = view.findViewById(R.id.tv_level_title);
        pbLevel = view.findViewById(R.id.pb_level);
        rowLevelMinutes = view.findViewById(R.id.row_level_minutes);
        rowLevelStreak = view.findViewById(R.id.row_level_streak);
        rowLevelSessions = view.findViewById(R.id.row_level_sessions);
        rowLevelScore = view.findViewById(R.id.row_level_score);
        tvLevelEligible = view.findViewById(R.id.tv_level_eligible);
        view.findViewById(R.id.btn_level_rules).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_progress_to_level_rules));
        tvJourneyTitle = view.findViewById(R.id.tv_journey_title);
        tvJourney = view.findViewById(R.id.tv_journey);
        llSkills = view.findViewById(R.id.ll_skills);
        tvSkillsNote = view.findViewById(R.id.tv_skills_note);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        tabWeek.setOnClickListener(v -> select(Tab.WEEK));
        tabMonth.setOnClickListener(v -> select(Tab.MONTH));
        tabAll.setOnClickListener(v -> select(Tab.ALL));

        viewModel = new ViewModelProvider(this).get(ProgressViewModel.class);
        viewModel.getProgress().observe(getViewLifecycleOwner(), data -> render());
        viewModel.getLevelHistory().observe(getViewLifecycleOwner(), data -> renderJourney());
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
        render();
    }

    @Override
    public void onResume() {
        super.onResume();
        viewModel.refresh();            // ngày mới, hoặc vừa có buổi luyện kết thúc ở nơi khác
    }

    private void select(Tab newTab) {
        tab = newTab;
        render();
    }

    private void render() {
        tabWeek.setSelected(tab == Tab.WEEK);
        tabMonth.setSelected(tab == Tab.MONTH);
        tabAll.setSelected(tab == Tab.ALL);
        tvJourneyTitle.setVisibility(tab == Tab.ALL ? View.VISIBLE : View.GONE);
        tvJourney.setVisibility(tab == Tab.ALL ? View.VISIBLE : View.GONE);
        renderJourney();

        ProgressResponse p = viewModel.getProgress().getValue();
        renderSkills(p == null ? null : p.skills);
        if (p == null || p.chart == null) {
            tvTotal.setText(R.string.progress_empty_value);
            tvChange.setVisibility(View.GONE);
            chart.setBars(java.util.Collections.emptyList(), 0, "");
            return;
        }

        List<Bar> bars;
        long seconds;
        int reached;
        int span;
        int goalLine = 0;
        switch (tab) {
            case MONTH:
                bars = ProgressStats.dailyBars(p.chart, ProgressStats.MONTH_DAYS);
                seconds = ProgressStats.lastSeconds(p.chart, ProgressStats.MONTH_DAYS);
                span = Math.min(ProgressStats.MONTH_DAYS, p.chart.size());
                reached = ProgressStats.daysReached(p.chart, ProgressStats.MONTH_DAYS);
                goalLine = p.today == null ? 0 : p.today.goalMinutes;
                tvTotalLabel.setText(R.string.progress_total_month);
                break;
            case ALL:
                bars = ProgressStats.weeklyBars(p.chart);
                seconds = p.totals == null ? 0 : p.totals.allSeconds;
                span = p.chart.size();
                reached = ProgressStats.daysReached(p.chart, p.chart.size());
                tvTotalLabel.setText(R.string.progress_total_all);
                break;
            default:
                bars = ProgressStats.dailyBars(p.chart, ProgressStats.WEEK_DAYS);
                seconds = ProgressStats.lastSeconds(p.chart, ProgressStats.WEEK_DAYS);
                span = Math.min(ProgressStats.WEEK_DAYS, p.chart.size());
                reached = ProgressStats.daysReached(p.chart, ProgressStats.WEEK_DAYS);
                goalLine = p.today == null ? 0 : p.today.goalMinutes;
                tvTotalLabel.setText(R.string.progress_total_week);
                break;
        }

        tvTotal.setText(getString(R.string.progress_minutes_format, ProgressStats.minutesOf(seconds)));
        renderChange(tab == Tab.WEEK ? ProgressStats.weekChangePercent(p.chart) : null);
        chart.setBars(bars, goalLine, goalLine > 0 ? getString(R.string.progress_goal_line, goalLine) : "");
        tvChartEmpty.setVisibility(seconds == 0 ? View.VISIBLE : View.GONE);

        tvTile1Value.setText(getString(R.string.progress_reached_format, reached, span));
        tvTile1Label.setText(tab == Tab.ALL ? R.string.progress_tile_reached_all : R.string.progress_tile_reached);
        tvTile2Value.setText(String.valueOf(p.streak == null ? 0 : p.streak.current));
        tvTile3Value.setText(String.valueOf(p.streak == null ? 0 : p.streak.best));

        renderLevel(p.level);
    }

    /**
     * "Kỹ năng so với tuần trước": bốn dòng (ngữ pháp, từ vựng, lưu loát, phát âm) với điểm tuần này và thay đổi; thiếu dữ liệu thì chỉ có dòng giải thích.
     * Không so được (thiếu một trong hai tuần) thì ẩn phần thay đổi, không hiện 0.
     */
    private void renderSkills(@Nullable ProgressSkills skills) {
        llSkills.removeAllViews();
        List<SkillRows.Row> rows = SkillRows.build(skills);
        if (rows.isEmpty()) {
            tvSkillsNote.setText(R.string.progress_skills_empty);
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < rows.size(); i++) {
            SkillRows.Row row = rows.get(i);
            View item = inflater.inflate(R.layout.item_skill_row, llSkills, false);
            ((TextView) item.findViewById(R.id.tv_skill_name)).setText(skillName(row.kind));
            ((TextView) item.findViewById(R.id.tv_skill_score)).setText(row.score == null ? getString(R.string.progress_empty_value) : String.valueOf(row.score));
            TextView change = item.findViewById(R.id.tv_skill_change);
            change.setText(row.changeLabel());
            change.setVisibility(row.direction() == SkillRows.Direction.NONE ? View.GONE : View.VISIBLE);
            change.setTextColor(row.direction() == SkillRows.Direction.UP ? 0xFF1FB86A
                    : row.direction() == SkillRows.Direction.DOWN ? 0xFFE5484D : 0xFFB8B8D0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = i == 0 ? 0 : Math.round(8 * getResources().getDisplayMetrics().density);
            llSkills.addView(item, lp);
        }
        tvSkillsNote.setText(getString(R.string.progress_skills_note, skills.sessionsThisWeek, skills.sessionsLastWeek));
    }

    private int skillName(@NonNull SkillRows.Kind kind) {
        switch (kind) {
            case GRAMMAR:
                return R.string.profile_skill_grammar;
            case VOCABULARY:
                return R.string.profile_skill_vocabulary;
            case FLUENCY:
                return R.string.progress_skill_fluency;
            case PRONUNCIATION:
            default:
                return R.string.profile_skill_pronunciation;
        }
    }

    /** Nhãn "% so với tuần trước": xanh khi tăng hoặc bằng, đỏ khi giảm; ẩn khi không so được (chưa đủ 14 ngày, hoặc tuần trước không nói phút nào). */
    private void renderChange(@Nullable Integer percent) {
        if (percent == null) {
            tvChange.setVisibility(View.GONE);
            return;
        }
        tvChange.setVisibility(View.VISIBLE);
        tvChange.setText(percent >= 0
                ? getString(R.string.progress_change_up, percent)
                : getString(R.string.progress_change_down, -percent));
        tvChange.setBackgroundTintList(ColorStateList.valueOf(percent >= 0 ? 0xFF1FB86A : 0xFFE5484D));
    }

    /** Thẻ lên trình độ: thanh chung, bốn thanh điều kiện và mốc thời gian sớm nhất được nâng. */
    private void renderLevel(@Nullable LevelProgress level) {
        if (level == null) {
            return;
        }
        pbLevel.setProgress(level.percent);
        boolean top = level.nextLevel == null;
        int visibility = top ? View.GONE : View.VISIBLE;
        rowLevelMinutes.setVisibility(visibility);
        rowLevelStreak.setVisibility(visibility);
        rowLevelSessions.setVisibility(visibility);
        rowLevelScore.setVisibility(visibility);
        tvLevelEligible.setVisibility(visibility);
        if (top) {
            tvLevelTitle.setText(getString(R.string.progress_level_top, level.currentLevel));
            return;
        }
        tvLevelTitle.setText(getString(R.string.progress_level_title, level.currentLevel, level.nextLevel, level.percent));
        renderCondition(rowLevelMinutes, R.string.progress_level_minutes, level.minutes);
        renderCondition(rowLevelStreak, R.string.progress_level_streak, level.streak);
        renderCondition(rowLevelSessions, R.string.progress_level_sessions, level.scoreSessions);
        renderCondition(rowLevelScore, R.string.progress_level_score, level.score);
        renderEligible(level.nextEligibleAt);
    }

    private void renderCondition(@NonNull View row, int format, @Nullable LevelCondition c) {
        if (c == null) {
            row.setVisibility(View.GONE);
            return;
        }
        ((TextView) row.findViewById(R.id.tv_condition)).setText(getString(format, c.current, c.required));
        ((ProgressBar) row.findViewById(R.id.pb_condition)).setProgress(LevelDisplay.percentOf(c.current, c.required));
    }

    /** Dù đủ các điều kiện trên, trước mốc này server vẫn chưa nâng. */
    private void renderEligible(@Nullable String nextEligibleAt) {
        LocalDate date = LevelDisplay.waitingUntil(nextEligibleAt, Instant.now(), ZoneId.systemDefault());
        if (date == null) {
            tvLevelEligible.setText(R.string.progress_level_eligible_now);
        } else {
            tvLevelEligible.setText(getString(R.string.progress_level_eligible_from,
                    String.format(Locale.ROOT, "%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear())));
        }
    }

    /** Tab Tất cả: hành trình trình độ, mỗi bước một dòng ("Bắt đầu ở A2" rồi "A2 → B1 (05/10/2026)"). Ngày theo giờ máy. */
    private void renderJourney() {
        LevelHistory history = viewModel == null ? null : viewModel.getLevelHistory().getValue();
        if (history == null || history.entries == null || history.entries.isEmpty()) {
            tvJourney.setText("");
            return;
        }
        ZoneId zone = ZoneId.systemDefault();
        StringBuilder sb = new StringBuilder();
        for (LevelHistoryEntry e : history.entries) {
            LocalDate date = HistoryRows.dateOf(e.createdAt, zone);
            String when = date == null ? "" : String.format(Locale.ROOT, " (%02d/%02d/%d)", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(e.fromLevel == null
                    ? getString(R.string.progress_journey_start, e.toLevel, when)
                    : getString(R.string.progress_journey_step, e.fromLevel, e.toLevel, when));
        }
        tvJourney.setText(sb);
    }
}
