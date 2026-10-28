package com.example.pairup.core.ui;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.Locale;

/**
 * Bottom sheet chọn giờ - Figma 252:1770.
 *
 * <p>Dùng chung cho Nhắc luyện tập ({@code profile/settings}) và Hẹn lịch luyện
 * ({@code chat}) nên nằm trong {@code core/ui/}. Hai {@link NumberPicker}: giờ 0-23 và
 * phút theo bước 5. Kết quả trả về cha qua {@link #REQUEST_KEY} với
 * {@link #RESULT_HOUR} / {@link #RESULT_MINUTE}.</p>
 */
public class TimePickerBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "time_picker_sheet";
    public static final String REQUEST_KEY = "time_picker_request";
    public static final String RESULT_HOUR = "hour";
    public static final String RESULT_MINUTE = "minute";

    private static final String ARG_HOUR = "arg_hour";
    private static final String ARG_MINUTE = "arg_minute";
    private static final String ARG_TITLE = "arg_title";
    private static final int MINUTE_STEP = 5;

    public static TimePickerBottomSheetFragment newInstance(int hour, int minute) {
        return newInstance(hour, minute, null);
    }

    /**
     * @param title tiêu đề sheet; {@code null} để dùng tiêu đề mặc định "Chọn giờ nhắc".
     */
    public static TimePickerBottomSheetFragment newInstance(int hour, int minute, String title) {
        TimePickerBottomSheetFragment fragment = new TimePickerBottomSheetFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_HOUR, hour);
        args.putInt(ARG_MINUTE, minute);
        if (title != null) {
            args.putString(ARG_TITLE, title);
        }
        fragment.setArguments(args);
        return fragment;
    }

    public TimePickerBottomSheetFragment() {
        super(R.layout.fragment_time_picker_bottom_sheet);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        int hour = args != null ? args.getInt(ARG_HOUR, 20) : 20;
        int minute = args != null ? args.getInt(ARG_MINUTE, 0) : 0;

        String title = args != null ? args.getString(ARG_TITLE) : null;
        if (title != null) {
            ((TextView) view.findViewById(R.id.tv_time_picker_title)).setText(title);
        }

        NumberPicker hourPicker = view.findViewById(R.id.picker_hour);
        NumberPicker minutePicker = view.findViewById(R.id.picker_minute);

        setupPicker(hourPicker, 24, hour);
        hourPicker.setFormatter(value -> String.format(Locale.getDefault(), "%02d", value));

        setupPicker(minutePicker, 60 / MINUTE_STEP, minute / MINUTE_STEP);
        minutePicker.setFormatter(value ->
                String.format(Locale.getDefault(), "%02d", value * MINUTE_STEP));

        view.findViewById(R.id.btn_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_done).setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putInt(RESULT_HOUR, hourPicker.getValue());
            result.putInt(RESULT_MINUTE, minutePicker.getValue() * MINUTE_STEP);
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
            dismiss();
        });
    }

    private void setupPicker(@NonNull NumberPicker picker, int count, int value) {
        picker.setMinValue(0);
        picker.setMaxValue(count - 1);
        picker.setWrapSelectorWheel(true);
        picker.setValue(Math.max(0, Math.min(count - 1, value)));
    }

    @Override
    public void onStart() {
        super.onStart();

        Dialog dialog = getDialog();
        if (dialog == null) {
            return;
        }
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (dialog instanceof BottomSheetDialog) {
            BottomSheetDialog sheetDialog = (BottomSheetDialog) dialog;
            FrameLayout sheet = sheetDialog.findViewById(
                    com.google.android.material.R.id.design_bottom_sheet);
            if (sheet == null) {
                return;
            }
            sheet.setBackgroundResource(android.R.color.transparent);
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            sheet.setLayoutParams(params);

            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }
}
