package com.example.pairup.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Bảng thao tác khi giữ lâu một tin của MÌNH: "Sửa tin nhắn" (chỉ hiện với tin chữ còn trong 15 phút, xem {@link MessageRules#canEdit}) và "Thu hồi tin nhắn".
 * Chọn hàng nào thì gửi {@link #REQUEST_KEY} kèm {@link #RESULT_ACTION}, {@link #RESULT_MESSAGE_ID}, {@link #RESULT_TEXT} cho {@link ChatFragment} rồi đóng bảng;
 * ChatFragment mở hộp thoại sửa hoặc xác nhận thu hồi. Cùng kiểu với {@link ChatOptionsBottomSheetFragment}.
 */
public class MessageActionsBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "message_actions_sheet";
    public static final String REQUEST_KEY = "message_actions_request";
    public static final String RESULT_ACTION = "action";
    public static final String RESULT_MESSAGE_ID = "messageId";
    public static final String RESULT_TEXT = "text";
    public static final String ACTION_EDIT = "edit";
    public static final String ACTION_DELETE = "delete";

    private static final String ARG_MESSAGE_ID = "messageId";
    private static final String ARG_TEXT = "text";
    private static final String ARG_CAN_EDIT = "canEdit";

    /** {@code text} là nội dung hiện tại của tin (điền sẵn vào hộp sửa); {@code canEdit} = false thì ẩn hàng Sửa. */
    @NonNull
    public static MessageActionsBottomSheetFragment newInstance(long messageId, @NonNull String text, boolean canEdit) {
        MessageActionsBottomSheetFragment fragment = new MessageActionsBottomSheetFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_MESSAGE_ID, messageId);
        args.putString(ARG_TEXT, text);
        args.putBoolean(ARG_CAN_EDIT, canEdit);
        fragment.setArguments(args);
        return fragment;
    }

    public MessageActionsBottomSheetFragment() {
        super(R.layout.fragment_message_actions_bottom_sheet);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = requireArguments();
        long messageId = args.getLong(ARG_MESSAGE_ID);
        String text = args.getString(ARG_TEXT, "");

        View edit = view.findViewById(R.id.row_message_edit);
        edit.setVisibility(args.getBoolean(ARG_CAN_EDIT) ? View.VISIBLE : View.GONE);
        edit.setOnClickListener(v -> sendAction(ACTION_EDIT, messageId, text));
        view.findViewById(R.id.row_message_delete).setOnClickListener(v -> sendAction(ACTION_DELETE, messageId, text));
    }

    /** Trả hành động đã chọn về màn cha (ChatFragment) rồi đóng bảng. */
    private void sendAction(@NonNull String action, long messageId, @NonNull String text) {
        Bundle result = new Bundle();
        result.putString(RESULT_ACTION, action);
        result.putLong(RESULT_MESSAGE_ID, messageId);
        result.putString(RESULT_TEXT, text);
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        dismiss();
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
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (dialog instanceof BottomSheetDialog) {
            BottomSheetDialog sheetDialog = (BottomSheetDialog) dialog;
            FrameLayout sheet = sheetDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet == null) {
                return;
            }
            sheet.setBackgroundResource(android.R.color.transparent);
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            sheet.setLayoutParams(params);

            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }
}
