package com.example.pairup.profile.settings;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.data.SettingsSync;

/**
 * Màn Cài đặt - Figma 242:978.
 *
 * <p>Đã nối đủ các row: Đổi mật khẩu, Thiết bị đăng nhập, Nhắc luyện tập, Giọng gia sư AI,
 * Quyền riêng tư, Trợ giúp và góp ý, Điều khoản sử dụng, Đăng xuất.</p>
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
        view.findViewById(R.id.row_reminder).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_reminder));
        view.findViewById(R.id.row_ai_voice).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_ai_voice));
        view.findViewById(R.id.row_privacy).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_privacy));
        view.findViewById(R.id.row_help).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_help));
        view.findViewById(R.id.row_terms).setOnClickListener(v ->
                navController.navigate(R.id.action_settings_to_terms));

        view.findViewById(R.id.btn_logout).setOnClickListener(v -> showLogoutDialog());

        // Thấy thay đổi cài đặt từ máy khác: kéo bản mới nhất về trước khi người dùng mở từng màn con
        new SettingsSync(requireContext(), new ProfileRepository()).pull();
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
