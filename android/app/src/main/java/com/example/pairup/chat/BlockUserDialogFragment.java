package com.example.pairup.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;

/**
 * Dialog "Chặn" - Figma 337:1474 (Frame 230).
 *
 * <p>Mở từ bottom sheet tùy chọn của màn Đoạn chat. "Hủy" chỉ đóng dialog;
 * "Chặn" sẽ chặn người này rồi quay về danh sách tin nhắn. Cụm "Cài đặt quyền
 * riêng tư" trong nội dung được tô trắng như Figma.
 * TODO: gọi API chặn người dùng khi backend sẵn sàng.</p>
 */
public class BlockUserDialogFragment extends DialogFragment {

    public static final String TAG = "block_user_dialog";

    private static final String ARG_NAME = "name";
    private static final String ARG_AVATAR_RES = "avatarRes";
    private static final String ARG_AVATAR_LETTER = "avatarLetter";

    /** Khung Figma 400px quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 343;

    public static BlockUserDialogFragment newInstance(
            @NonNull String name, int avatarRes, @Nullable String avatarLetter) {
        BlockUserDialogFragment fragment = new BlockUserDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_NAME, name);
        args.putInt(ARG_AVATAR_RES, avatarRes);
        args.putString(ARG_AVATAR_LETTER, avatarLetter);
        fragment.setArguments(args);
        return fragment;
    }

    public BlockUserDialogFragment() {
        super(R.layout.dialog_chat_block);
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
                .setText(getString(R.string.chat_block_dialog_title, name));
        TextView messageView = view.findViewById(R.id.tv_chat_dialog_message);
        messageView.setText(buildMessage(name));
        view.findViewById(R.id.btn_chat_dialog_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_chat_dialog_confirm).setOnClickListener(v -> confirm(name));
    }

    /** Nội dung có hai màu: câu chính #E0C7EB, "Cài đặt quyền riêng tư" màu trắng. */
    private CharSequence buildMessage(@NonNull String name) {
        String privacy = getString(R.string.chat_block_dialog_privacy);
        String message = getString(R.string.chat_block_dialog_message, name, privacy);

        SpannableStringBuilder builder = new SpannableStringBuilder(message);
        int start = message.indexOf(privacy);
        if (start >= 0) {
            builder.setSpan(
                    new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.white)),
                    start,
                    start + privacy.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return builder;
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
        // TODO: gọi API chặn người dùng; hiện chỉ báo trên máy.
        Toast.makeText(requireContext(),
                getString(R.string.chat_block_done, name), Toast.LENGTH_SHORT).show();

        Fragment parent = getParentFragment();
        dismiss();
        if (parent != null) {
            NavHostFragment.findNavController(parent).navigateUp();
        }
    }
}
