package com.example.pairup.profile.settings;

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

/**
 * Dialog xác nhận bỏ chặn một người trong màn Quyền riêng tư.
 *
 * <p>Kết quả trả về cha qua {@link #REQUEST_KEY} với {@link #RESULT_NAME} khi người dùng
 * chọn "Bỏ chặn". Nhấn "Hủy" chỉ đóng dialog.</p>
 */
public class ConfirmUnblockDialogFragment extends DialogFragment {

    public static final String TAG = "unblock_confirm";
    public static final String REQUEST_KEY = "unblock_request";
    public static final String RESULT_NAME = "unblock_name";
    /** Mã cuộc trò chuyện của người được bỏ chặn (dùng để gọi API bỏ chặn). */
    public static final String RESULT_CONVERSATION_ID = "unblock_conversation_id";

    private static final String ARG_NAME = "name";
    private static final String ARG_CONVERSATION_ID = "conversation_id";

    /** Khung Figma 390x340 quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 334;

    public static ConfirmUnblockDialogFragment newInstance(long conversationId, String name) {
        ConfirmUnblockDialogFragment fragment = new ConfirmUnblockDialogFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_CONVERSATION_ID, conversationId);
        args.putString(ARG_NAME, name);
        fragment.setArguments(args);
        return fragment;
    }

    public ConfirmUnblockDialogFragment() {
        super(R.layout.dialog_confirm_unblock);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        String name = getArguments() != null ? getArguments().getString(ARG_NAME, "") : "";
        long conversationId = getArguments() != null ? getArguments().getLong(ARG_CONVERSATION_ID, -1) : -1;

        TextView title = view.findViewById(R.id.tv_unblock_title);
        TextView message = view.findViewById(R.id.tv_unblock_message);
        title.setText(getString(R.string.privacy_unblock_dialog_title, name));
        message.setText(getString(R.string.privacy_unblock_dialog_message, name));

        view.findViewById(R.id.btn_unblock_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_unblock_confirm).setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putString(RESULT_NAME, name);
            result.putLong(RESULT_CONVERSATION_ID, conversationId);
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
            dismiss();
        });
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
}
