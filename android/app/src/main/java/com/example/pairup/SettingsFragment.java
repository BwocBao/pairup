package com.example.pairup;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

/**
 * Màn Cài đặt - Figma 242:978.
 *
 * <p>Đã nối: Đổi mật khẩu, Trợ giúp và góp ý, Điều khoản sử dụng, Đăng xuất.
 * Các row còn lại chờ màn hình/API tương ứng.</p>
 */
public class SettingsFragment extends Fragment {

    public SettingsFragment() {
        super(R.layout.fragment_settings);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        view.findViewById(R.id.row_change_password).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_change_password));
        view.findViewById(R.id.row_devices).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_devices));
        view.findViewById(R.id.row_help).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_help));
        view.findViewById(R.id.row_terms).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_terms));

        view.findViewById(R.id.btn_logout).setOnClickListener(v -> showLogoutDialog());

        // TODO: Giọng gia sư AI / Nhắc nhở luyện tập / Quyền riêng tư chờ màn hình/API.
    }

    /** Dialog xác nhận đăng xuất (Figma 192:314). */
    private void showLogoutDialog() {
        if (getParentFragmentManager().isStateSaved()
                || getParentFragmentManager().findFragmentByTag(LogoutDialogFragment.TAG) != null) {
            return;
        }
        new LogoutDialogFragment()
                .show(getParentFragmentManager(), LogoutDialogFragment.TAG);
    }
}
