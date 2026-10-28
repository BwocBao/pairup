package com.example.pairup.call;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;

/**
 * Dialog "Chặn" khi đang gọi - Figma 393:2181 (Frame 285).
 *
 * <p>"Hủy" chỉ đóng dialog; "Chặn" gửi {@link #REQUEST_KEY} cho {@link CallFragment}
 * để báo đã chặn. Chưa có backend nên chỉ đổi trạng thái trên máy
 * (TODO: gọi API chặn người dùng).</p>
 */
public class CallBlockDialogFragment extends DialogFragment {

    public static final String TAG = "call_block_dialog";
    public static final String REQUEST_KEY = "call_block_result";

    private static final String ARG_NAME = "name";
    private static final String ARG_AVATAR_RES = "avatarRes";
    private static final String ARG_AVATAR_LETTER = "avatarLetter";

    /** Khung Figma 400px quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 343;

    public static CallBlockDialogFragment newInstance(
            @NonNull String name, int avatarRes, @Nullable String avatarLetter) {
        CallBlockDialogFragment fragment = new CallBlockDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_NAME, name);
        args.putInt(ARG_AVATAR_RES, avatarRes);
        args.putString(ARG_AVATAR_LETTER, avatarLetter);
        fragment.setArguments(args);
        return fragment;
    }

    public CallBlockDialogFragment() {
        super(R.layout.dialog_call_block);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        String name = args != null ? args.getString(ARG_NAME, "") : "";
        int avatarRes = args != null ? args.getInt(ARG_AVATAR_RES, 0) : 0;
        String avatarLetter = args != null ? args.getString(ARG_AVATAR_LETTER) : null;

        ChatAvatar.bind(view, avatarRes, avatarLetter);
        ((TextView) view.findViewById(R.id.tv_call_block_title))
                .setText(getString(R.string.call_block_title, name));
        ((TextView) view.findViewById(R.id.tv_call_block_message))
                .setText(getString(R.string.call_block_message, name));

        view.findViewById(R.id.btn_call_block_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_call_block_confirm).setOnClickListener(v -> confirm());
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

    private void confirm() {
        // TODO: gọi API chặn người dùng; hiện chỉ báo về CallFragment.
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, new Bundle());
        dismiss();
    }
}
