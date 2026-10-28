package com.example.pairup.auth.register;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.example.pairup.R;

/**
 * Bước chọn trình độ nói tiếng Anh (màn "Tạo tài khoản 2" - Figma 211:1428).
 *
 * <p>Trong luồng hiện tại đây là bước 2, ngay sau khi nhập thông tin tài khoản.
 * Nhãn hiển thị "A1 - A2"/"B1 - B2"/"C1 - C2" tương ứng mã backend "A1"/"B1"/"C1".</p>
 */
public class RegisterStep2Fragment extends Fragment {

    private static final String STATE_SELECTED_LEVEL = "state_selected_level";
    private static final int NO_SELECTION = -1;

    /** Nhãn hiển thị tương ứng với 3 card trình độ (dùng cho màn hình hoàn tất). */
    private static final int[] LEVEL_LABEL_RES = new int[]{
            R.string.register_level_a,
            R.string.register_level_b,
            R.string.register_level_c
    };

    /** Mã trình độ backend chấp nhận cho từng card. */
    private static final String[] LEVEL_CODES = new String[]{"A1", "B1", "C1"};

    private final View[] levelCards = new View[3];
    private int selectedLevel = NO_SELECTION;

    public RegisterStep2Fragment() {
        super(R.layout.fragment_register_step2);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        levelCards[0] = view.findViewById(R.id.cardLevelA);
        levelCards[1] = view.findViewById(R.id.cardLevelB);
        levelCards[2] = view.findViewById(R.id.cardLevelC);

        for (int i = 0; i < levelCards.length; i++) {
            final int index = i;
            levelCards[i].setOnClickListener(v -> selectLevel(index));
        }

        if (savedInstanceState != null) {
            selectedLevel = savedInstanceState.getInt(STATE_SELECTED_LEVEL, NO_SELECTION);
            renderSelection();
        }

        view.findViewById(R.id.btnContinue).setOnClickListener(v -> {
            if (selectedLevel == NO_SELECTION) {
                Toast.makeText(requireContext(), R.string.register_step2_required, Toast.LENGTH_SHORT).show();
                return;
            }
            RegisterActivity activity = (RegisterActivity) requireActivity();
            activity.getViewModel().saveLevel(getSelectedLevelCode(), getSelectedLevelLabel());
            activity.goToNextStep();
        });
    }

    /**
     * Nhãn của trình độ đang chọn, ví dụ "B1 - B2" (rỗng nếu chưa chọn).
     */
    public String getSelectedLevelLabel() {
        if (selectedLevel < 0 || selectedLevel >= LEVEL_LABEL_RES.length) {
            return "";
        }
        return getString(LEVEL_LABEL_RES[selectedLevel]);
    }

    /** Mã trình độ gửi lên backend, ví dụ "B1" (rỗng nếu chưa chọn). */
    public String getSelectedLevelCode() {
        if (selectedLevel < 0 || selectedLevel >= LEVEL_CODES.length) {
            return "";
        }
        return LEVEL_CODES[selectedLevel];
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_SELECTED_LEVEL, selectedLevel);
    }

    private void selectLevel(int index) {
        selectedLevel = index;
        renderSelection();
    }

    private void renderSelection() {
        for (int i = 0; i < levelCards.length; i++) {
            boolean isSelected = i == selectedLevel;
            levelCards[i].setBackgroundResource(
                    isSelected ? R.drawable.bg_level_card_selected : R.drawable.bg_level_card
            );
            levelCards[i].setSelected(isSelected);
        }
    }
}
