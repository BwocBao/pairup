package com.example.pairup.profile;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;

/**
 * Tab Hồ sơ - Figma 236:870.
 * Bấm icon bút chì -> Chỉnh sửa hồ sơ; bấm icon cài đặt -> Cài đặt.
 */
public class ProfileFragment extends Fragment {

    public ProfileFragment() {
        super(R.layout.fragment_profile);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);

        view.findViewById(R.id.btn_edit_profile).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_edit));

        view.findViewById(R.id.btn_settings).setOnClickListener(v ->
                navController.navigate(R.id.action_profile_to_settings));

        // TODO: mở màn "Tiến bộ" (chưa có destination trong nav graph).
        view.findViewById(R.id.btn_see_progress).setOnClickListener(v -> {
        });

        // TODO: mở màn "Lịch sử luyện tập" (chưa có destination trong nav graph).
        view.findViewById(R.id.row_history).setOnClickListener(v -> {
        });

        // TODO: mở chi tiết chuỗi ngày luyện tập (chưa có destination trong nav graph).
        view.findViewById(R.id.card_streak).setOnClickListener(v -> {
        });

        // TODO: bấm avatar / badge camera -> chọn ảnh mới khi có API upload ảnh.
    }
}
