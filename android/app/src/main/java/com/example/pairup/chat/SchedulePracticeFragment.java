package com.example.pairup.chat;

import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.reminder.ReminderScheduler;
import com.example.pairup.core.ui.TimePickerBottomSheetFragment;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.Calendar;
import java.util.Locale;

/**
 * Màn Hẹn lịch luyện - Figma 337:1779.
 *
 * <p>Mở từ hàng "Hẹn lịch" trong bottom sheet tùy chọn của màn Đoạn chat. Người dùng
 * chọn ngày trên lịch tháng, chạm ô giờ để mở {@link TimePickerBottomSheetFragment}
 * (giống màn Nhắc luyện tập), bật/tắt nhắc trước 10 phút rồi bấm "Đặt lịch".</p>
 *
 * <p>Lịch hẹn được gửi vào đoạn chat dưới dạng thẻ lịch hẹn (xem {@link ChatAppointment}); server lưu như một tin chữ nên
 * người kia cũng thấy. Bật "Nhắc tôi trước 10 phút" thì {@link ReminderScheduler} đặt báo thức trên máy này, tới giờ máy đổ chuông
 * như báo thức. Giờ hẹn đã qua thì không đặt được.</p>
 */
public class SchedulePracticeFragment extends Fragment {

    /** Đối số: tên người sẽ luyện cùng, để ghi vào thông báo nhắc. */
    public static final String ARG_PEER_NAME = "peerName";
    /** Đối số (tùy chọn): mốc giờ hẹn đang có khi mở từ nút "Thay đổi" trên thẻ lịch hẹn. */
    public static final String ARG_APPOINTMENT_MILLIS = "appointmentMillis";

    /** Cha nhận kết quả đặt lịch để gửi thẻ vào đoạn chat. */
    public static final String REQUEST_KEY = "schedule_practice_request";
    public static final String RESULT_APPOINTMENT_MILLIS = "appointmentMillis";

    private static final int DEFAULT_HOUR = 20;
    private static final int DEFAULT_MINUTE = 0;

    /** Ô ngày cao 46dp, vòng tròn ngày 26dp - quy đổi từ Figma 337:1897 (54px, 30px). */
    private static final int DAY_CELL_HEIGHT_DP = 46;
    private static final int DAY_CIRCLE_DP = 26;

    private LinearLayout calendarGrid;
    private TextView monthLabel;
    private TextView timeLabel;
    private TextView reminderStatus;
    private MaterialSwitch reminderSwitch;
    private String peerName = "";

    /** Tháng đang hiển thị (luôn là ngày 1) và ngày đang chọn. */
    private Calendar shownMonth;
    private Calendar selectedDay;

    private int hour = DEFAULT_HOUR;
    private int minute = DEFAULT_MINUTE;

    public SchedulePracticeFragment() {
        super(R.layout.fragment_chat_schedule_practice);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        calendarGrid = view.findViewById(R.id.calendar_grid);
        monthLabel = view.findViewById(R.id.tv_month);
        timeLabel = view.findViewById(R.id.tv_schedule_time);
        reminderStatus = view.findViewById(R.id.tv_reminder_status);

        Calendar today = Calendar.getInstance();
        shownMonth = firstDayOfMonth(today);
        selectedDay = (Calendar) today.clone();

        Bundle args = getArguments();
        peerName = args == null ? "" : args.getString(ARG_PEER_NAME, "");
        long existingAppointment = args == null ? 0 : args.getLong(ARG_APPOINTMENT_MILLIS, 0);
        if (existingAppointment > 0) {
            // Mở từ "Thay đổi": chọn sẵn đúng ngày và giờ của lịch đang có.
            Calendar existing = Calendar.getInstance();
            existing.setTimeInMillis(existingAppointment);
            selectedDay = (Calendar) existing.clone();
            shownMonth = firstDayOfMonth(existing);
            hour = existing.get(Calendar.HOUR_OF_DAY);
            minute = existing.get(Calendar.MINUTE);
        }

        view.findViewById(R.id.btn_prev_month).setOnClickListener(v -> shiftMonth(-1));
        view.findViewById(R.id.btn_next_month).setOnClickListener(v -> shiftMonth(1));
        view.findViewById(R.id.card_time).setOnClickListener(v -> openTimePicker());

        reminderSwitch = view.findViewById(R.id.switch_reminder);
        reminderSwitch.setOnCheckedChangeListener((button, checked) ->
                reminderStatus.setText(checked ? R.string.reminder_on : R.string.reminder_off));

        getParentFragmentManager().setFragmentResultListener(
                TimePickerBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    hour = bundle.getInt(TimePickerBottomSheetFragment.RESULT_HOUR, hour);
                    minute = bundle.getInt(TimePickerBottomSheetFragment.RESULT_MINUTE, minute);
                    updateTimeLabel();
                });

        view.findViewById(R.id.btn_book).setOnClickListener(v -> book(navController));

        renderCalendar();
        updateTimeLabel();
    }

    // ------------------------------------------------------------------ lịch tháng

    /** Đổi tháng đang xem; nếu ngày đang chọn không thuộc tháng mới thì chọn ngày 1. */
    private void shiftMonth(int delta) {
        shownMonth.add(Calendar.MONTH, delta);
        shownMonth.set(Calendar.DAY_OF_MONTH, 1);
        if (selectedDay.get(Calendar.MONTH) != shownMonth.get(Calendar.MONTH)
                || selectedDay.get(Calendar.YEAR) != shownMonth.get(Calendar.YEAR)) {
            selectedDay = dayOf(shownMonth, 1);
        }
        renderCalendar();
    }

    /** Dựng lại lưới ngày của {@link #shownMonth}, đánh dấu {@link #selectedDay}. */
    private void renderCalendar() {
        monthLabel.setText(getString(
                R.string.schedule_month,
                shownMonth.get(Calendar.MONTH) + 1,
                shownMonth.get(Calendar.YEAR)));

        calendarGrid.removeAllViews();

        Calendar firstDay = (Calendar) shownMonth.clone();
        firstDay.set(Calendar.DAY_OF_MONTH, 1);
        // Calendar.DAY_OF_WEEK: CN = 1 ... T7 = 7. Lịch bắt đầu từ thứ Hai.
        int leadingBlanks = (firstDay.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        int daysInMonth = firstDay.getActualMaximum(Calendar.DAY_OF_MONTH);
        int rows = (leadingBlanks + daysInMonth + 6) / 7;

        int day = 1;
        for (int rowIndex = 0; rowIndex < rows; rowIndex++) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(DAY_CELL_HEIGHT_DP)));

            for (int column = 0; column < 7; column++) {
                int index = rowIndex * 7 + column;
                FrameLayout cell = new FrameLayout(requireContext());
                cell.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

                if (index >= leadingBlanks && day <= daysInMonth) {
                    addDayCell(cell, day);
                    day++;
                }
                row.addView(cell);
            }
            calendarGrid.addView(row);
        }
    }

    private void addDayCell(@NonNull FrameLayout cell, int dayOfMonth) {
        boolean selected = selectedDay.get(Calendar.YEAR) == shownMonth.get(Calendar.YEAR)
                && selectedDay.get(Calendar.MONTH) == shownMonth.get(Calendar.MONTH)
                && selectedDay.get(Calendar.DAY_OF_MONTH) == dayOfMonth;

        TextView label = new TextView(requireContext());
        label.setLayoutParams(new FrameLayout.LayoutParams(
                dp(DAY_CIRCLE_DP), dp(DAY_CIRCLE_DP), Gravity.CENTER));
        label.setGravity(Gravity.CENTER);
        label.setText(String.valueOf(dayOfMonth));
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setIncludeFontPadding(false);
        label.setTypeface(ResourcesCompat.getFont(requireContext(),
                selected ? R.font.inter_bold : R.font.inter_regular));
        if (selected) {
            label.setBackgroundResource(R.drawable.bg_calendar_day_selected);
        }

        cell.addView(label);
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setOnClickListener(v -> {
            selectedDay = dayOf(shownMonth, dayOfMonth);
            renderCalendar();
        });
    }

    // ------------------------------------------------------------------ giờ luyện

    private void openTimePicker() {
        TimePickerBottomSheetFragment
                .newInstance(hour, minute, getString(R.string.schedule_time_picker_title))
                .show(getParentFragmentManager(), TimePickerBottomSheetFragment.TAG);
    }

    private void updateTimeLabel() {
        timeLabel.setText(String.format(Locale.getDefault(), "%02d : %02d", hour, minute));
    }

    private void book(@NonNull NavController navController) {
        String date = String.format(Locale.getDefault(), "%02d/%02d",
                selectedDay.get(Calendar.DAY_OF_MONTH),
                selectedDay.get(Calendar.MONTH) + 1);
        String time = String.format(Locale.getDefault(), "%02d : %02d", hour, minute);

        Calendar appointment = (Calendar) selectedDay.clone();
        appointment.set(Calendar.HOUR_OF_DAY, hour);
        appointment.set(Calendar.MINUTE, minute);
        appointment.set(Calendar.SECOND, 0);
        appointment.set(Calendar.MILLISECOND, 0);
        if (appointment.getTimeInMillis() <= System.currentTimeMillis()) {
            Toast.makeText(requireContext(), R.string.schedule_past, Toast.LENGTH_SHORT).show();
            return;                                    // ở lại màn để chọn lại ngày hoặc giờ
        }

        boolean remind = reminderSwitch.isChecked();
        boolean scheduled = ReminderScheduler.addAppointment(requireContext(), appointment.getTimeInMillis(), peerName, remind);
        String message = getString(scheduled ? R.string.schedule_booked_reminder : R.string.schedule_booked, time, date);
        if (scheduled && !ReminderScheduler.canNotify(requireContext())) {
            message = getString(R.string.reminder_need_permission);     // đã đặt nhưng máy đang chặn thông báo của app
        }
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();

        // Đoạn chat nhận mốc giờ này để gửi thẻ lịch hẹn cho cả hai bên.
        Bundle result = new Bundle();
        result.putLong(RESULT_APPOINTMENT_MILLIS, appointment.getTimeInMillis());
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);

        navController.navigateUp();
    }

    // ------------------------------------------------------------------ tiện ích

    @NonNull
    private static Calendar firstDayOfMonth(@NonNull Calendar source) {
        Calendar month = (Calendar) source.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);
        return month;
    }

    @NonNull
    private static Calendar dayOf(@NonNull Calendar month, int dayOfMonth) {
        Calendar day = (Calendar) month.clone();
        day.set(Calendar.DAY_OF_MONTH, dayOfMonth);
        return day;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
