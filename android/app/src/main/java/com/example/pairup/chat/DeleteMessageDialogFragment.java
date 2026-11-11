package com.example.pairup.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.example.pairup.R;

/**
 * Hộp thoại xác nhận thu hồi tin nhắn (không thể hoàn tác): "Hủy" chỉ đóng, "Thu hồi" gửi {@link #REQUEST_KEY} kèm mã tin cho {@link ChatFragment}
 * (gọi {@link ChatViewModel#deleteMessage}).
 */
public class DeleteMessageDialogFragment extends DialogFragment {

    public static final String TAG = "delete_message_dialog";
    public static final String REQUEST_KEY = "delete_message_result";
    public static final String RESULT_MESSAGE_ID = "messageId";

    private static final String ARG_MESSAGE_ID = "messageId";
    private static final int DIALOG_WIDTH_DP = 343;

    @NonNull
    public static DeleteMessageDialogFragment newInstance(long messageId) {
        DeleteMessageDialogFragment fragment = new DeleteMessageDialogFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_MESSAGE_ID, messageId);
        fragment.setArguments(args);
        return fragment;
    }

    public DeleteMessageDialogFragment() {
        super(R.layout.dialog_chat_delete_message);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        long messageId = requireArguments().getLong(ARG_MESSAGE_ID);
        view.findViewById(R.id.btn_delete_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_delete_confirm).setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putLong(RESULT_MESSAGE_ID, messageId);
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
