package com.example.pairup.profile;

import android.net.Uri;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.example.pairup.R;
import com.example.pairup.network.ApiModels.User;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Các việc với ảnh đại diện dùng chung cho màn Hồ sơ và Chỉnh sửa hồ sơ: bấm vào ảnh thì hiện menu "Chọn ảnh từ thư viện" / "Xóa ảnh hiện tại".
 *
 * <p>Chọn ảnh bằng bộ chọn ảnh của hệ thống (Photo Picker, tự lùi về trình chọn tệp trên máy cũ): app KHÔNG cần xin quyền đọc ảnh/bộ nhớ.
 * Phải tạo đối tượng này trong {@code onCreate} của Fragment (việc đăng ký bộ chọn ảnh phải xong trước khi Fragment hiện lên).</p>
 */
final class AvatarActions {

    private final Fragment host;
    private final ProfileViewModel viewModel;
    private final ActivityResultLauncher<PickVisualMediaRequest> picker;

    AvatarActions(@NonNull Fragment host, @NonNull ProfileViewModel viewModel) {
        this.host = host;
        this.viewModel = viewModel;
        this.picker = host.registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::onPicked);
    }

    /** Hiện menu đổi ảnh; mục "Xóa ảnh hiện tại" chỉ có khi người dùng đang có ảnh. */
    void showMenu() {
        if (!host.isAdded() || Boolean.TRUE.equals(viewModel.getAvatarBusy().getValue())) {
            return;
        }
        User user = viewModel.getUser().getValue();
        boolean hasAvatar = user != null && user.avatarUrl != null && !user.avatarUrl.isEmpty();

        String[] items = hasAvatar
                ? new String[]{host.getString(R.string.avatar_menu_pick), host.getString(R.string.avatar_menu_remove)}
                : new String[]{host.getString(R.string.avatar_menu_pick)};

        new MaterialAlertDialogBuilder(host.requireContext())
                .setTitle(R.string.avatar_menu_title)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        picker.launch(new PickVisualMediaRequest.Builder()
                                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                                .build());
                    } else {
                        viewModel.deleteAvatar();
                    }
                })
                .setNegativeButton(R.string.avatar_menu_cancel, null)
                .show();
    }

    private void onPicked(Uri uri) {
        if (uri == null || !host.isAdded()) {
            return;                                          // người dùng đóng bộ chọn ảnh mà không chọn gì
        }
        Toast.makeText(host.requireContext(), R.string.avatar_uploading, Toast.LENGTH_SHORT).show();
        viewModel.uploadAvatar(host.requireContext().getContentResolver(), uri);
    }
}
