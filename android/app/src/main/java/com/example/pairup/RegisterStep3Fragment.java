package com.example.pairup;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.pairup.network.ApiModels.RegisterResponse;
import com.example.pairup.viewmodel.RegisterViewModel;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;

/**
 * Bước chọn mục tiêu (nhiều lựa chọn), thời lượng luyện mỗi ngày và bật/tắt nhắc luyện
 * (màn "Tạo tài khoản 3" - Figma 227:492).
 *
 * <p>Đây là bước 3 (bước cuối cùng nhập dữ liệu): bấm "Hoàn tất" sẽ gom đủ tài khoản,
 * trình độ, mục tiêu để gọi API đăng ký. Thành công thì sang bước xác nhận email.</p>
 */
public class RegisterStep3Fragment extends Fragment {

    private static final String STATE_GOALS = "state_goals";
    private static final String STATE_DURATION_INDEX = "state_duration_index";
    private static final String STATE_REMINDER = "state_reminder";

    private static final int[] GOAL_VIEW_IDS = new int[]{
            R.id.chipDaily,
            R.id.chipTravel,
            R.id.chipWork,
            R.id.chipExam,
            R.id.chipEntertainment
    };

    /** Mã mục tiêu backend chấp nhận, cùng thứ tự với {@link #GOAL_VIEW_IDS}. */
    private static final String[] GOAL_CODES = new String[]{
            "DAILY", "TRAVEL", "WORK", "EXAM", "FUN"
    };

    private static final int[] DURATION_VIEW_IDS = new int[]{
            R.id.pill5,
            R.id.pill10,
            R.id.pill15,
            R.id.pill30
    };

    /** Số phút tương ứng với từng pill thời lượng (đúng danh sách backend cho phép). */
    private static final int[] DURATION_MINUTES = new int[]{5, 10, 15, 30};

    /** Nhãn mục tiêu tương ứng với từng chip (dùng cho màn hình hoàn tất). */
    private static final int[] GOAL_LABEL_RES = new int[]{
            R.string.register_goal_daily,
            R.string.register_goal_travel,
            R.string.register_goal_work,
            R.string.register_goal_exam,
            R.string.register_goal_entertainment
    };

    /** Mặc định chọn 10 phút mỗi ngày. */
    private static final int DEFAULT_DURATION_INDEX = 1;

    private final View[] goalChips = new View[GOAL_VIEW_IDS.length];
    private final boolean[] selectedGoals = new boolean[GOAL_VIEW_IDS.length];
    private final View[] durationPills = new View[DURATION_VIEW_IDS.length];

    private int selectedDurationIndex = DEFAULT_DURATION_INDEX;
    private MaterialSwitch switchReminder;
    private Button btnFinish;
    private RegisterViewModel viewModel;

    public RegisterStep3Fragment() {
        super(R.layout.fragment_register_step3);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RegisterActivity activity = (RegisterActivity) requireActivity();
        viewModel = activity.getViewModel();

        bindGoalChips(view);
        bindDurationPills(view);
        bindReminder(view);

        if (savedInstanceState != null) {
            boolean[] savedGoals = savedInstanceState.getBooleanArray(STATE_GOALS);
            if (savedGoals != null && savedGoals.length == selectedGoals.length) {
                System.arraycopy(savedGoals, 0, selectedGoals, 0, selectedGoals.length);
            }
            selectedDurationIndex = savedInstanceState.getInt(STATE_DURATION_INDEX, DEFAULT_DURATION_INDEX);
            switchReminder.setChecked(savedInstanceState.getBoolean(STATE_REMINDER, false));
        }

        renderGoals();
        renderDuration();

        btnFinish = view.findViewById(R.id.btnFinish);
        btnFinish.setOnClickListener(v -> finishRegistration());

        observeRegistration();
    }

    private void observeRegistration() {
        viewModel.getRegisterBusy().observe(getViewLifecycleOwner(), busy -> {
            boolean running = Boolean.TRUE.equals(busy);
            btnFinish.setEnabled(!running);
            btnFinish.setText(running
                    ? R.string.register_btn_processing
                    : R.string.register_btn_finish);
        });

        viewModel.getRegisterSuccess().observe(getViewLifecycleOwner(), event -> {
            RegisterResponse response = event.getContentIfNotHandled();
            if (response == null) {
                return;
            }
            Toast.makeText(requireContext(), R.string.register_verify_sent, Toast.LENGTH_SHORT).show();
            ((RegisterActivity) requireActivity()).goToVerificationStep();
        });

        viewModel.getRegisterError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBooleanArray(STATE_GOALS, selectedGoals.clone());
        outState.putInt(STATE_DURATION_INDEX, selectedDurationIndex);
        outState.putBoolean(STATE_REMINDER, switchReminder != null && switchReminder.isChecked());
    }

    private void bindGoalChips(View view) {
        for (int i = 0; i < GOAL_VIEW_IDS.length; i++) {
            goalChips[i] = view.findViewById(GOAL_VIEW_IDS[i]);
            final int index = i;
            goalChips[i].setOnClickListener(v -> {
                selectedGoals[index] = !selectedGoals[index];
                renderGoals();
            });
        }
    }

    private void bindDurationPills(View view) {
        for (int i = 0; i < DURATION_VIEW_IDS.length; i++) {
            durationPills[i] = view.findViewById(DURATION_VIEW_IDS[i]);
            final int index = i;
            durationPills[i].setOnClickListener(v -> {
                selectedDurationIndex = index;
                renderDuration();
            });
        }
    }

    private void bindReminder(View view) {
        switchReminder = view.findViewById(R.id.switchReminder);
        // Bấm vào cả hàng (không chỉ công tắc) để bật/tắt nhắc luyện.
        view.findViewById(R.id.cardReminder).setOnClickListener(v ->
                switchReminder.setChecked(!switchReminder.isChecked())
        );
    }

    private void renderGoals() {
        for (int i = 0; i < goalChips.length; i++) {
            boolean isSelected = selectedGoals[i];
            goalChips[i].setBackgroundResource(
                    isSelected ? R.drawable.bg_level_card_selected : R.drawable.bg_level_card
            );
            goalChips[i].setSelected(isSelected);
        }
    }

    private void renderDuration() {
        for (int i = 0; i < durationPills.length; i++) {
            durationPills[i].setBackgroundResource(
                    i == selectedDurationIndex
                            ? R.drawable.bg_duration_pill_selected
                            : R.drawable.bg_duration_pill
            );
        }
    }

    private boolean hasSelectedGoal() {
        for (boolean selected : selectedGoals) {
            if (selected) {
                return true;
            }
        }
        return false;
    }

    private void finishRegistration() {
        if (!hasSelectedGoal()) {
            Toast.makeText(requireContext(), R.string.register_step3_required, Toast.LENGTH_SHORT).show();
            return;
        }

        // Gom đủ dữ liệu rồi mới gọi đăng ký: backend nhận tất cả trong một lần,
        // và trình độ không sửa được sau khi tạo tài khoản.
        viewModel.saveGoals(
                getSelectedGoalCodes(),
                getSelectedGoals(),
                getSelectedDurationMinutes()
        );
        viewModel.register();
    }

    /** Nhãn các mục tiêu đang chọn, ví dụ "Giao tiếp hằng ngày", "Công việc". */
    private ArrayList<String> getSelectedGoals() {
        ArrayList<String> goals = new ArrayList<>();
        for (int i = 0; i < selectedGoals.length; i++) {
            if (selectedGoals[i]) {
                goals.add(getString(GOAL_LABEL_RES[i]));
            }
        }
        return goals;
    }

    /** Mã các mục tiêu đang chọn, ví dụ "DAILY", "WORK". */
    private ArrayList<String> getSelectedGoalCodes() {
        ArrayList<String> goals = new ArrayList<>();
        for (int i = 0; i < selectedGoals.length; i++) {
            if (selectedGoals[i]) {
                goals.add(GOAL_CODES[i]);
            }
        }
        return goals;
    }

    /** Số phút luyện mỗi ngày theo pill đang chọn. */
    private int getSelectedDurationMinutes() {
        if (selectedDurationIndex < 0 || selectedDurationIndex >= DURATION_MINUTES.length) {
            return DURATION_MINUTES[DEFAULT_DURATION_INDEX];
        }
        return DURATION_MINUTES[selectedDurationIndex];
    }
}
