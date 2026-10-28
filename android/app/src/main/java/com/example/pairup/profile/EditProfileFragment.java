package com.example.pairup.profile;

import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;

/**
 * Màn Chỉnh sửa hồ sơ - Figma 245:1311.
 * Dữ liệu hiện là tĩnh; việc lưu sẽ gọi API khi backend sẵn sàng.
 */
public class EditProfileFragment extends Fragment {

    public EditProfileFragment() {
        super(R.layout.fragment_edit_profile);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        EditText etDisplayName = view.findViewById(R.id.et_display_name);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        // TODO: mở bảng chọn ngôn ngữ mẹ đẻ (chưa có danh sách ngôn ngữ / API cập nhật).
        view.findViewById(R.id.row_language).setOnClickListener(v -> {
        });

        view.findViewById(R.id.btn_save).setOnClickListener(v -> {
            String displayName = etDisplayName.getText().toString().trim();
            if (displayName.isEmpty()) {
                etDisplayName.setError(getString(R.string.edit_profile_name_required));
                return;
            }
            // TODO: gọi API cập nhật hồ sơ; hiện chỉ phản hồi tại chỗ.
            Toast.makeText(requireContext(), R.string.edit_profile_saved, Toast.LENGTH_SHORT).show();
            navController.navigateUp();
        });
    }
}
