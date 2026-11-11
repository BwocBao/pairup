package com.example.pairup.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.example.pairup.R;

/**
 * Hộp thoại sửa tin nhắn: ô nhập điền sẵn nội dung cũ, "Hủy" đóng lại, "Lưu" gửi {@link #REQUEST_KEY} kèm mã tin và nội dung mới cho {@link ChatFragment}
 * (gọi {@link ChatViewModel#editMessage}). Nội dung rỗng hoặc không đổi thì chỉ đóng hộp, không gọi server.
 */
public class EditMessageDialogFragment extends DialogFragment {

    public static final String TAG = "edit_message_dialog";
    public static final String REQUEST_KEY = "edit_message_result";
    public static final String RESULT_MESSAGE_ID = "messageId";
    public static final String RESULT_TEXT = "text";

    private static final String ARG_MESSAGE_ID = "messageId";
    private static final String ARG_TEXT = "text";
    private static final int DIALOG_WIDTH_DP = 343;

    @NonNull
    public static EditMessageDialogFragment newInstance(long messageId, @NonNull String text) {
        EditMessageDialogFragment fragment = new EditMessageDialogFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_MESSAGE_ID, messageId);
        args.putString(ARG_TEXT, text);
        fragment.setArguments(args);
        return fragment;
    }

    public EditMessageDialogFragment() {
        super(R.layout.dialog_chat_edit_message);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = requireArguments();
        long messageId = args.getLong(ARG_MESSAGE_ID);
        String original = args.getString(ARG_TEXT, "");

        EditText input = view.findViewById(R.id.et_edit_message);
        if (savedInstanceState == null) {
            input.setText(original);     // xoay màn hình thì EditText tự khôi phục chữ đang gõ dở, không ghi đè
        }
        input.setSelection(input.getText().length());
        input.requestFocus();

        view.findViewById(R.id.btn_edit_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_edit_save).setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (!text.isEmpty() && !text.equals(original.trim())) {
                Bundle result = new Bundle();
                result.putLong(RESULT_MESSAGE_ID, messageId);
                result.putString(RESULT_TEXT, text);
                getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
            }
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
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
}
