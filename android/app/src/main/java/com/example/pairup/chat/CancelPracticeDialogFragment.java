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
import androidx.lifecycle.ViewModelProvider;

import com.example.pairup.R;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.core.ui.ChatAvatar;

/**
 * Dialog "Hủy bạn luyện" - Figma 335:2542 (Frame 229).
 *
 * <p>Mở từ bottom sheet tùy chọn của màn Đoạn chat. "Giữ lại" chỉ đóng dialog;
 * "Hủy bạn" gọi {@code DELETE /api/conversations/{id}/friend} rồi ở lại đoạn chat (lịch sử còn, thanh kết bạn đổi về "Kết bạn").</p>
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
        Fragment parent = getParentFragment();
        if (parent == null) {
            dismiss();
            return;
        }
        View confirmButton = requireView().findViewById(R.id.btn_chat_dialog_confirm);
        confirmButton.setEnabled(false);
        android.content.Context app = requireContext().getApplicationContext();
        // ViewModel của đoạn chat đã có sẵn (hộp thoại chỉ mở được từ đoạn chat), nên thanh kết bạn tự cập nhật theo kết quả
        new ViewModelProvider(parent).get(ChatViewModel.class).unfriend(new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                Toast.makeText(app, app.getString(R.string.chat_cancel_practice_done, name), Toast.LENGTH_SHORT).show();
                if (isAdded()) {
                    dismiss();
                }
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
                View root = getView();
                if (root != null) {
                    root.findViewById(R.id.btn_chat_dialog_confirm).setEnabled(true);
                }
            }
        });
    }
}
