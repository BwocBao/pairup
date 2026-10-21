package com.example.pairup;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

/**
 * Tab Hồ sơ - Figma 2098:2330.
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

        // TODO: bấm avatar / badge camera -> chọn ảnh mới khi có API upload ảnh.
    }
}
