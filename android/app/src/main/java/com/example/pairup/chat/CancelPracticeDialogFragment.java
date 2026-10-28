package com.example.pairup.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;

/**
 * Dialog "Hủy bạn luyện" - Figma 335:2542 (Frame 229).
 *
 * <p>Mở từ bottom sheet tùy chọn của màn Đoạn chat. "Giữ lại" chỉ đóng dialog;
 * "Hủy bạn" sẽ hủy kết đôi rồi quay về danh sách tin nhắn.
 * TODO: gọi API hủy bạn luyện khi backend sẵn sàng.</p>
 */
public class CancelPracticeDialogFragment extends DialogFragment {

    public static final String TAG = "cancel_practice_dialog";

    private static final String ARG_NAME = "name";
    private static final String ARG_AVATAR_RES = "avatarRes";
    private static final String ARG_AVATAR_LETTER = "avatarLetter";

    /** Khung Figma 400px quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 343;

    public static CancelPracticeDialogFragment newInstance(
            @NonNull String name, int avatarRes, @Nullable String avatarLetter) {
        CancelPracticeDialogFragment fragment = new CancelPracticeDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_NAME, name);
        args.putInt(ARG_AVATAR_RES, avatarRes);
        args.putString(ARG_AVATAR_LETTER, avatarLetter);
        fragment.setArguments(args);
        return fragment;
    }

    public CancelPracticeDialogFragment() {
        super(R.layout.dialog_chat_cancel_practice);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        String name = args != null ? args.getString(ARG_NAME, "") : "";
        int avatarRes = args != null ? args.getInt(ARG_AVATAR_RES, 0) : 0;
        String avatarLetter = args != null ? args.getString(ARG_AVATAR_LETTER) : null;

        ChatAvatar.bind(view, avatarRes, avatarLetter);
        ((TextView) view.findViewById(R.id.tv_chat_dialog_title))
                .setText(getString(R.string.chat_cancel_practice_dialog_title, name));
        ((TextView) view.findViewById(R.id.tv_chat_dialog_message))
                .setText(getString(R.string.chat_cancel_practice_dialog_message, name));

        view.findViewById(R.id.btn_chat_dialog_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_chat_dialog_confirm).setOnClickListener(v -> confirm(name));
    }

    @Override
    public void onStart() {
        super.onStart();

        Dialog dialog = getDialog();
        if (dialog == null) {
            return;
        }
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int width = Math.round(DIALOG_WIDTH_DP * getResources().getDisplayMetrics().density);
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void confirm(@NonNull String name) {
        // TODO: gọi API hủy bạn luyện; hiện chỉ báo trên máy.
        Toast.makeText(requireContext(),
                getString(R.string.chat_cancel_practice_done, name), Toast.LENGTH_SHORT).show();

        Fragment parent = getParentFragment();
        dismiss();
        if (parent != null) {
            NavHostFragment.findNavController(parent).navigateUp();
        }
    }
}
