package com.example.pairup.profile.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.core.ui.TimePickerBottomSheetFragment;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.Locale;

/**
 * Màn Nhắc luyện tập - Figma 252:1578.
 *
 * <p>Bật/tắt nhắc, chọn giờ nhắc qua bottom sheet và chọn các thứ trong tuần.
 * Khi công tắc tắt, hai nhóm "GIỜ NHẮC" và "NHẮC VÀO CÁC NGÀY" bị làm mờ và không chạm được.</p>
 *
 * <p>Dữ liệu lưu tạm ở {@link SettingsPrefs}; TODO: đẩy lên API khi có backend.</p>
 */
public class ReminderFragment extends Fragment {

    private static final String KEY_ENABLED = "reminder_enabled";
    private static final String KEY_HOUR = "reminder_hour";
    private static final String KEY_MINUTE = "reminder_minute";
    private static final String KEY_DAYS = "reminder_days";

    /** Bit 0 = T2 ... bit 6 = CN. */
    private static final int ALL_DAYS = 0x7F;
    private static final int DEFAULT_HOUR = 20;
    private static final int DEFAULT_MINUTE = 0;

    private static final int[] DAY_VIEW_IDS = {
            R.id.day_2, R.id.day_3, R.id.day_4, R.id.day_5,
            R.id.day_6, R.id.day_7, R.id.day_cn
    };

    private SharedPreferences prefs;
    private MaterialSwitch switchReminder;
    private View sectionTime;
    private View sectionDays;
    private View cardTime;
    private TextView tvStatus;
    private TextView tvTime;

    private int hour = DEFAULT_HOUR;
    private int minute = DEFAULT_MINUTE;
    private int dayMask = ALL_DAYS;

    public ReminderFragment() {
        super(R.layout.fragment_reminder);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        prefs = SettingsPrefs.get(requireContext());
        switchReminder = view.findViewById(R.id.switch_reminder);
        sectionTime = view.findViewById(R.id.section_time);
        sectionDays = view.findViewById(R.id.section_days);
        cardTime = view.findViewById(R.id.card_time);
        tvStatus = view.findViewById(R.id.tv_reminder_status);
        tvTime = view.findViewById(R.id.tv_reminder_time);

        hour = prefs.getInt(KEY_HOUR, DEFAULT_HOUR);
        minute = prefs.getInt(KEY_MINUTE, DEFAULT_MINUTE);
        dayMask = prefs.getInt(KEY_DAYS, ALL_DAYS);
        boolean enabled = prefs.getBoolean(KEY_ENABLED, false);

        bindDays(view);
        updateTimeLabel();

        switchReminder.setChecked(enabled);
        applyEnabled(enabled);
        switchReminder.setOnCheckedChangeListener((button, checked) -> applyEnabled(checked));

        cardTime.setOnClickListener(v -> openTimePicker());

        getParentFragmentManager().setFragmentResultListener(
                TimePickerBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    hour = bundle.getInt(TimePickerBottomSheetFragment.RESULT_HOUR, hour);
                    minute = bundle.getInt(TimePickerBottomSheetFragment.RESULT_MINUTE, minute);
                    updateTimeLabel();
                });

        view.findViewById(R.id.btn_save).setOnClickListener(v -> save(navController));
    }

    /** Gắn trạng thái chọn và sự kiện chạm cho 7 chip thứ. */
    private void bindDays(@NonNull View root) {
        for (int i = 0; i < DAY_VIEW_IDS.length; i++) {
            final int bit = 1 << i;
            View chip = root.findViewById(DAY_VIEW_IDS[i]);
            chip.setSelected((dayMask & bit) != 0);
            chip.setOnClickListener(v -> {
                boolean selected = !v.isSelected();
                v.setSelected(selected);
                if (selected) {
                    dayMask |= bit;
                } else {
                    dayMask &= ~bit;
                }
            });
        }
    }

    /** Bật/tắt nhóm giờ nhắc và nhóm chọn thứ (Figma 252:1737 - trạng thái mờ). */
    private void applyEnabled(boolean enabled) {
        float alpha = enabled ? 1f : 0.4f;
        sectionTime.setAlpha(alpha);
        sectionDays.setAlpha(alpha);

        cardTime.setClickable(enabled);
        cardTime.setFocusable(enabled);

        for (int id : DAY_VIEW_IDS) {
            View chip = requireView().findViewById(id);
            chip.setClickable(enabled);
            chip.setFocusable(enabled);
        }

        tvStatus.setText(enabled ? R.string.reminder_on : R.string.reminder_off);
    }

    private void updateTimeLabel() {
        tvTime.setText(String.format(Locale.getDefault(), "%02d : %02d", hour, minute));
    }

    private void openTimePicker() {
        if (!cardTime.isClickable()) {
            return;
        }
        TimePickerBottomSheetFragment.newInstance(hour, minute)
                .show(getParentFragmentManager(), TimePickerBottomSheetFragment.TAG);
    }

    private void save(@NonNull NavController navController) {
        prefs.edit()
                .putBoolean(KEY_ENABLED, switchReminder.isChecked())
                .putInt(KEY_HOUR, hour)
                .putInt(KEY_MINUTE, minute)
                .putInt(KEY_DAYS, dayMask)
                .apply();
        // TODO: đồng bộ lịch nhắc lên API khi có backend.
        Toast.makeText(requireContext(), R.string.reminder_saved, Toast.LENGTH_SHORT).show();
        navController.navigateUp();
    }
}
