package com.example.pairup.progress;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

/**
 * Màn "Quy tắc tính điểm": định nghĩa đầy đủ điều kiện tự nâng trình độ và công thức chấm điểm buổi luyện AI.
 *
 * <p>Nội dung TĨNH trong strings.xml (level_rules_*). Các con số phải khớp server: {@code pairup.level.*}, {@code pairup.ai.score.*},
 * {@code pairup.goal.min-session-seconds}, giới hạn buổi
 * ({@code pairup.ai.daily-session-limit}, {@code max-turns}, {@code max-duration}, {@code session-idle-timeout}) trong application.yaml và công thức ở {@code ScoreCalculator}. Đổi bên server thì sửa chữ ở đây.</p>
 */
public class LevelRulesFragment extends Fragment {

    public LevelRulesFragment() {
        super(R.layout.fragment_level_rules);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        view.findViewById(R.id.btn_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());
    }
}
