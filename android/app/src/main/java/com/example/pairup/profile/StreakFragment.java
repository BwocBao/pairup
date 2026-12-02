package com.example.pairup.profile;

import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.network.ApiModels.ProgressDay;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.progress.ProgressStats;
import com.example.pairup.progress.ProgressViewModel;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Màn Chuỗi ngày luyện - Figma 287:919.
 *
 * <p>Hiện chuỗi ngày hiện tại, kỷ lục, lịch tháng (ngày đã luyện tô hồng, hôm nay có ngọn lửa
 * nhỏ cạnh số ngày) và lời nhắc luyện thêm để giữ chuỗi. Số liệu lấy từ {@code GET /api/progress}
 * dùng chung với màn Tiến bộ và màn Hồ sơ; lịch dựng từ biểu đồ 90 ngày nên các tháng cũ hơn
 * không có dấu.</p>
 */
public class StreakFragment extends Fragment {

    private static final int CELL_HEIGHT_DP = 38;
    private static final int CIRCLE_SIZE_DP = 30;
    private static final int FLAME_WIDTH_DP = 12;
    private static final int FLAME_HEIGHT_DP = 16;
    private static final int CALENDAR_ROWS = 6;

    private ProgressViewModel viewModel;

    private TextView tvStreakDays;
    private TextView tvStreakRecord;
    private TextView tvMonth;
    private TextView tvHint;
    private View btnPrevMonth;
    private View btnNextMonth;
    private View cardHint;
    private LinearLayout calendar;

    /** Ngày "hôm nay" theo server (ngày cuối của biểu đồ), dùng để đánh dấu ngọn lửa. */
    private LocalDate today = LocalDate.now();
    /** Các ngày đã luyện, lấy từ biểu đồ 90 ngày. */
    private final Set<LocalDate> practicedDays = new HashSet<>();
    /** Tháng đang xem; null cho tới khi có dữ liệu lần đầu. */
    @Nullable
    private YearMonth displayedMonth;

    public StreakFragment() {
        super(R.layout.fragment_streak);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(ProgressViewModel.class);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvStreakDays = view.findViewById(R.id.tv_streak_days);
        tvStreakRecord = view.findViewById(R.id.tv_streak_record);
        tvMonth = view.findViewById(R.id.tv_month);
        tvHint = view.findViewById(R.id.tv_streak_hint);
        btnPrevMonth = view.findViewById(R.id.btn_prev_month);
        btnNextMonth = view.findViewById(R.id.btn_next_month);
        cardHint = view.findViewById(R.id.card_streak_hint);
        calendar = view.findViewById(R.id.calendar);
        // Chưa có dữ liệu thì chưa hiện thẻ gợi ý (tránh khung rỗng)
        cardHint.setVisibility(View.GONE);

        view.findViewById(R.id.btn_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).popBackStack());

        btnPrevMonth.setOnClickListener(v -> shiftMonth(-1));
        btnNextMonth.setOnClickListener(v -> shiftMonth(1));

        viewModel.getProgress().observe(getViewLifecycleOwner(), data -> {
            if (data != null) {
                render(data);
            }
        });
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null && isAdded()) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        // số liệu đổi sau mỗi buổi luyện
        viewModel.refresh();
    }

    private void render(@NonNull ProgressResponse data) {
        today = todayOf(data.chart);
        practicedDays.clear();
        if (data.chart != null) {
            for (ProgressDay day : data.chart) {
                if (ProgressStats.seconds(day) > 0) {
                    LocalDate date = parse(day.date);
                    if (date != null) {
                        practicedDays.add(date);
                    }
                }
            }
        }

        int current = data.streak == null ? 0 : data.streak.current;
        int best = data.streak == null ? 0 : data.streak.best;
        tvStreakDays.setText(getString(R.string.streak_days_format, current));
        tvStreakRecord.setText(getString(R.string.goal_streak_record, best));

        YearMonth currentMonth = YearMonth.from(today);
        if (displayedMonth == null || displayedMonth.isAfter(currentMonth)) {
            displayedMonth = currentMonth;
        }

        renderHint(data, current);
        renderMonth();
    }

    /** Lời nhắc "Luyện thêm X phút..." (số phút tô trắng); hôm nay đã đạt thì báo đã giữ chuỗi. */
    private void renderHint(@NonNull ProgressResponse data, int currentStreak) {
        if (data.today == null) {
            cardHint.setVisibility(View.GONE);
            return;
        }
        cardHint.setVisibility(View.VISIBLE);

        int doneMinutes = ProgressStats.minutesOf(data.today.doneSeconds);
        int remaining = Math.max(0, data.today.goalMinutes - doneMinutes);
        if (remaining == 0) {
            tvHint.setText(R.string.streak_hint_done);
            return;
        }

        String prefix = getString(R.string.streak_hint_prefix);
        String minutes = getString(R.string.streak_minutes_format, remaining);
        String suffix = getString(currentStreak > 0
                ? R.string.streak_hint_suffix_keep
                : R.string.streak_hint_suffix_start);
        SpannableString text = new SpannableString(prefix + minutes + suffix);
        text.setSpan(new ForegroundColorSpan(
                        ContextCompat.getColor(requireContext(), R.color.white)),
                prefix.length(), prefix.length() + minutes.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tvHint.setText(text);
    }

    private void shiftMonth(int delta) {
        if (displayedMonth == null) {
            return;
        }
        YearMonth target = displayedMonth.plusMonths(delta);
        if (target.isAfter(YearMonth.from(today))) {
            return;
        }
        displayedMonth = target;
        renderMonth();
    }

    private void renderMonth() {
        if (displayedMonth == null) {
            return;
        }
        tvMonth.setText(getString(R.string.streak_month_format,
                displayedMonth.getMonthValue(), displayedMonth.getYear()));

        boolean canGoNext = displayedMonth.isBefore(YearMonth.from(today));
        btnNextMonth.setEnabled(canGoNext);
        btnNextMonth.setAlpha(canGoNext ? 1f : 0.35f);

        buildCalendar(displayedMonth);
    }

    /** 6 hàng x 7 ô, thứ hai ở cột đầu; ngày đã luyện là chấm hồng, hôm nay có thêm ngọn lửa. */
    private void buildCalendar(@NonNull YearMonth month) {
        calendar.removeAllViews();
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        int dayCount = month.lengthOfMonth();
        Typeface numberTypeface = ResourcesCompat.getFont(requireContext(), R.font.inter_medium);
        int white = ContextCompat.getColor(requireContext(), R.color.white);
        Drawable doneCircle = ContextCompat.getDrawable(requireContext(), R.drawable.bg_streak_day_done);

        for (int row = 0; row < CALENDAR_ROWS; row++) {
            LinearLayout rowView = new LinearLayout(requireContext());
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(CELL_HEIGHT_DP)));

            for (int col = 0; col < 7; col++) {
                int dayOfMonth = row * 7 + col - offset + 1;
                FrameLayout cell = new FrameLayout(requireContext());
                cell.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

                if (dayOfMonth >= 1 && dayOfMonth <= dayCount) {
                    LocalDate date = month.atDay(dayOfMonth);
                    boolean practiced = practicedDays.contains(date);
                    if (date.equals(today)) {
                        cell.addView(todayCell(dayOfMonth, numberTypeface, white, doneCircle, practiced),
                                new FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                        dp(CIRCLE_SIZE_DP), Gravity.CENTER));
                    } else {
                        cell.addView(dayNumber(dayOfMonth, numberTypeface, white, doneCircle, practiced),
                                new FrameLayout.LayoutParams(
                                        dp(CIRCLE_SIZE_DP), dp(CIRCLE_SIZE_DP), Gravity.CENTER));
                    }
                }
                rowView.addView(cell);
            }
            calendar.addView(rowView);
        }
    }

    /**
     * Ô "hôm nay": vẫn hiện số ngày như mọi ô, thêm ngọn lửa nhỏ bên cạnh để đánh dấu. Trước đây
     * ngọn lửa thay chỗ số ngày nên ngày hôm nay nhìn như bị che mất.
     */
    @NonNull
    private View todayCell(int dayOfMonth, @NonNull Typeface typeface, int color,
                           @NonNull Drawable doneCircle, boolean practiced) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        TextView number = dayNumber(dayOfMonth, typeface, color, doneCircle, practiced);
        row.addView(number, new LinearLayout.LayoutParams(dp(CIRCLE_SIZE_DP), dp(CIRCLE_SIZE_DP)));

        ImageView flame = new ImageView(requireContext());
        flame.setImageResource(R.drawable.ic_streak_flame_small);
        flame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams flameParams =
                new LinearLayout.LayoutParams(dp(FLAME_WIDTH_DP), dp(FLAME_HEIGHT_DP));
        flameParams.setMarginStart(dp(1));
        row.addView(flame, flameParams);
        return row;
    }

    @NonNull
    private TextView dayNumber(int dayOfMonth, @NonNull Typeface typeface, int color,
                               @NonNull Drawable doneCircle, boolean practiced) {
        TextView number = new TextView(requireContext());
        number.setText(String.valueOf(dayOfMonth));
        number.setGravity(Gravity.CENTER);
        number.setTextColor(color);
        number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        number.setTypeface(typeface);
        if (practiced) {
            number.setBackground(doneCircle.getConstantState() == null
                    ? doneCircle
                    : doneCircle.getConstantState().newDrawable().mutate());
        }
        return number;
    }

    @NonNull
    private LocalDate todayOf(@Nullable List<ProgressDay> chart) {
        if (chart != null && !chart.isEmpty()) {
            LocalDate last = parse(chart.get(chart.size() - 1).date);
            if (last != null) {
                return last;
            }
        }
        return LocalDate.now();
    }

    @Nullable
    private static LocalDate parse(@Nullable String isoDate) {
        try {
            return LocalDate.parse(isoDate);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
