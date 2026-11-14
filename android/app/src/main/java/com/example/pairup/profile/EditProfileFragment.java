package com.example.pairup.profile;

import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;
import com.example.pairup.core.ui.AvatarImages;
import com.example.pairup.network.ApiModels.User;
import com.google.android.material.imageview.ShapeableImageView;

/**
 * Màn Chỉnh sửa hồ sơ - Figma 245:1311.
 *
 * <p>Sửa được tên hiển thị (1 đến 50 ký tự) và ảnh đại diện (bấm vào ảnh: chọn ảnh mới hoặc xóa ảnh). Trình độ tiếng Anh và email chỉ để xem: trình độ do
 * hệ thống xếp qua bài kiểm tra, email là định danh tài khoản. Dữ liệu lấy từ {@link ProfileViewModel} dùng chung với màn Hồ sơ.</p>
 */
public class EditProfileFragment extends Fragment {

    private static final int MAX_NAME_LENGTH = 50;

    private ProfileViewModel viewModel;
    private AvatarActions avatarActions;
    private boolean nameFilled;

    public EditProfileFragment() {
        super(R.layout.fragment_edit_profile);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        avatarActions = new AvatarActions(this, viewModel);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        EditText etDisplayName = view.findViewById(R.id.et_display_name);
        TextView btnSave = view.findViewById(R.id.btn_save);
        ShapeableImageView avatar = view.findViewById(R.id.iv_edit_avatar);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());
        view.findViewById(R.id.btn_edit_avatar).setOnClickListener(v -> avatarActions.showMenu());

        btnSave.setOnClickListener(v -> {
            String displayName = etDisplayName.getText().toString().trim();
            if (displayName.isEmpty()) {
                etDisplayName.setError(getString(R.string.edit_profile_name_required));
                return;
            }
            if (displayName.length() > MAX_NAME_LENGTH) {
                etDisplayName.setError(getString(R.string.edit_profile_name_too_long, MAX_NAME_LENGTH));
                return;
            }
            User current = viewModel.getUser().getValue();
            if (current != null && displayName.equals(current.displayName)) {
                navController.navigateUp();                  // không đổi gì thì khỏi gọi server
                return;
            }
            viewModel.saveDisplayName(displayName);
        });

        viewModel.getUser().observe(getViewLifecycleOwner(), user -> {
            if (user == null) {
                return;
            }
            if (!nameFilled) {                               // chỉ điền tên lần đầu, để không ghi đè chữ người dùng đang gõ
                etDisplayName.setText(user.displayName);
                etDisplayName.setSelection(etDisplayName.getText().length());
                nameFilled = true;
            }
            ((TextView) view.findViewById(R.id.tv_email)).setText(user.email);
            String level = user.level == null ? "" : user.level.trim();
            ((TextView) view.findViewById(R.id.tv_level)).setText(level.isEmpty()
                    ? getString(R.string.edit_profile_level_unknown) : level);
            AvatarImages.bind(avatar, user.avatarUrl, user.displayName);
        });

        viewModel.getSaving().observe(getViewLifecycleOwner(), saving -> {
            boolean running = Boolean.TRUE.equals(saving);
            btnSave.setEnabled(!running);
            btnSave.setText(running ? R.string.edit_profile_saving : R.string.edit_profile_save);
        });
        viewModel.getAvatarBusy().observe(getViewLifecycleOwner(), busy ->
                avatar.setAlpha(Boolean.TRUE.equals(busy) ? 0.5f : 1f));

        viewModel.getNotice().observe(getViewLifecycleOwner(), event -> {
            ProfileViewModel.Notice notice = event.getContentIfNotHandled();
            if (notice == null) {
                return;
            }
            switch (notice) {
                case SAVED:
                    Toast.makeText(requireContext(), R.string.edit_profile_saved, Toast.LENGTH_SHORT).show();
                    navController.navigateUp();
                    break;
                case AVATAR_UPDATED:
                    Toast.makeText(requireContext(), R.string.avatar_updated, Toast.LENGTH_SHORT).show();
                    break;
                case AVATAR_REMOVED:
                    Toast.makeText(requireContext(), R.string.avatar_removed, Toast.LENGTH_SHORT).show();
                    break;
            }
        });
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });

        if (viewModel.getUser().getValue() == null) {
            viewModel.refresh();                             // vào thẳng màn này mà chưa có hồ sơ (hiếm): tải về
        }
    }
}
