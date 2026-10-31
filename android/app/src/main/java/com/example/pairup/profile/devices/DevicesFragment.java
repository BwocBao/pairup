package com.example.pairup.profile.devices;

import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import java.util.List;

/**
 * Màn Thiết bị đăng nhập - Figma 169:431.
 *
 * <p>Card "THIẾT BỊ NÀY" là máy đang cầm; các card còn lại là thiết bị khác đang đăng nhập cùng tài khoản. Cả hai lấy từ server
 * qua {@link DevicesViewModel} ({@code GET /api/users/me/sessions}).</p>
 *
 * <p>Nút "Đăng xuất" trên từng card mở dialog {@code 179:285}, nút "Đăng xuất khỏi tất cả
 * các thiết bị" mở dialog {@code 232:697}; xác nhận xong thì gọi server, thiết bị biến mất khỏi danh
 * sách khi server đã thu hồi phiên. Đăng xuất tất cả có trạng thái "Đang đăng xuất..." (Figma 208:288).
 * "Tất cả" ở đây là mọi thiết bị KHÁC; máy này ở lại (đăng xuất máy này dùng nút trong Cài đặt).</p>
 */
public class DevicesFragment extends Fragment {

    /** Khoảng cách giữa các card - Figma 20-29px -> 20dp. */
    private static final int CARD_GAP_DP = 20;

    private DevicesViewModel viewModel;

    private LinearLayout currentContainer;
    private LinearLayout otherContainer;
    private TextView tvSectionOther;
    private View btnLogoutAll;
    private View progressLoggingOut;
    private TextView tvLogoutAll;

    public DevicesFragment() {
        super(R.layout.fragment_devices);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(this).get(DevicesViewModel.class);

        currentContainer = view.findViewById(R.id.current_container);
        otherContainer = view.findViewById(R.id.other_container);
        tvSectionOther = view.findViewById(R.id.tv_section_other);
        btnLogoutAll = view.findViewById(R.id.btn_logout_all);
        progressLoggingOut = view.findViewById(R.id.progress_logging_out);
        tvLogoutAll = view.findViewById(R.id.tv_logout_all);

        view.findViewById(R.id.btn_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        btnLogoutAll.setOnClickListener(v -> showLogoutAllDialog());

        getParentFragmentManager().setFragmentResultListener(
                ConfirmLogoutDialogFragment.RESULT_KEY, getViewLifecycleOwner(), this::onLogoutConfirmed);

        viewModel.getCurrent().observe(getViewLifecycleOwner(), device -> renderCurrent());
        viewModel.getOthers().observe(getViewLifecycleOwner(), devices -> renderOthers());
        viewModel.getLoggingOutAll().observe(getViewLifecycleOwner(), running -> updateLogoutAllButton());
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });

        viewModel.load();
    }

    /** Vẽ card "THIẾT BỊ NÀY". Hệ điều hành lấy từ chính máy này vì server không lưu. */
    private void renderCurrent() {
        DeviceSession current = viewModel.getCurrent().getValue();
        currentContainer.removeAllViews();
        if (current == null) {
            return;
        }
        View card = getLayoutInflater().inflate(R.layout.item_device_current, currentContainer, false);
        ((TextView) card.findViewById(R.id.tvDeviceIcon)).setText(current.getIcon());
        ((TextView) card.findViewById(R.id.tvDeviceName)).setText(current.name);
        ((TextView) card.findViewById(R.id.tvDeviceOs)).setText(getString(R.string.devices_os_android, Build.VERSION.RELEASE));
        currentContainer.addView(card);
    }

    /** Vẽ lại danh sách thiết bị khác. */
    private void renderOthers() {
        otherContainer.removeAllViews();
        List<DeviceSession> others = viewModel.getOthers().getValue();
        if (others == null) {
            others = java.util.Collections.emptyList();
        }
        int gap = Math.round(CARD_GAP_DP * getResources().getDisplayMetrics().density);

        for (int i = 0; i < others.size(); i++) {
            DeviceSession device = others.get(i);
            View card = getLayoutInflater()
                    .inflate(R.layout.item_device_other, otherContainer, false);

            ((TextView) card.findViewById(R.id.tvDeviceIcon)).setText(device.getIcon());
            ((TextView) card.findViewById(R.id.tvDeviceName)).setText(device.name);
            // Server không biết hệ điều hành / vị trí của thiết bị khác nên bỏ dòng này
            card.findViewById(R.id.tvDeviceOs).setVisibility(View.GONE);
            ((TextView) card.findViewById(R.id.tvDeviceLastActive)).setText(device.lastActive);
            card.findViewById(R.id.btnDeviceLogout)
                    .setOnClickListener(v -> showDeviceLogoutDialog(device));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                params.topMargin = gap;
            }
            otherContainer.addView(card, params);
        }

        tvSectionOther.setVisibility(others.isEmpty() ? View.GONE : View.VISIBLE);
        updateLogoutAllButton();
    }

    /** Đồng bộ trạng thái nút đăng xuất tất cả với danh sách + trạng thái đang xử lý. */
    private void updateLogoutAllButton() {
        List<DeviceSession> others = viewModel.getOthers().getValue();
        boolean hasOthers = others != null && !others.isEmpty();
        boolean loggingOut = Boolean.TRUE.equals(viewModel.getLoggingOutAll().getValue());

        progressLoggingOut.setVisibility(loggingOut ? View.VISIBLE : View.GONE);
        tvLogoutAll.setText(loggingOut ? R.string.devices_logging_out : R.string.devices_logout_all);
        btnLogoutAll.setEnabled(!loggingOut && hasOthers);
        btnLogoutAll.setAlpha(hasOthers || loggingOut ? 1f : 0.5f);
    }

    private void showDeviceLogoutDialog(DeviceSession device) {
        showDialog(ConfirmLogoutDialogFragment.newInstance(
                device.id,
                R.string.devices_dialog_single_title,
                R.string.devices_dialog_single_message,
                R.string.devices_logout));
    }

    private void showLogoutAllDialog() {
        List<DeviceSession> others = viewModel.getOthers().getValue();
        boolean loggingOut = Boolean.TRUE.equals(viewModel.getLoggingOutAll().getValue());
        if (others == null || others.isEmpty() || loggingOut) {
            return;
        }
        showDialog(ConfirmLogoutDialogFragment.newInstance(
                null,
                R.string.devices_dialog_all_title,
                R.string.devices_dialog_all_message,
                R.string.devices_dialog_all_confirm));
    }

    /** Tránh mở trùng dialog khi bấm nhanh 2 lần hoặc khi state đã lưu. */
    private void showDialog(@NonNull ConfirmLogoutDialogFragment dialog) {
        FragmentManager manager = getParentFragmentManager();
        if (manager.isStateSaved()
                || manager.findFragmentByTag(ConfirmLogoutDialogFragment.TAG) != null) {
            return;
        }
        dialog.show(manager, ConfirmLogoutDialogFragment.TAG);
    }

    /** Nhận kết quả từ dialog: deviceId null = đăng xuất tất cả thiết bị khác. */
    private void onLogoutConfirmed(@NonNull String requestKey, @NonNull Bundle result) {
        String deviceId = result.getString(ConfirmLogoutDialogFragment.RESULT_DEVICE_ID);
        if (deviceId == null) {
            viewModel.logoutAllOthers();
            return;
        }
        viewModel.logout(deviceId);
    }
}
