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
 * Bottom sheet tùy chọn đoạn chat - Figma 346:1530 (Frame 234).
 *
 * <p>Bốn hành động: Hủy bạn luyện, Chặn, Báo cáo, Hẹn lịch. Chọn hàng nào thì gửi
 * {@link #REQUEST_KEY} kèm {@link #RESULT_ACTION} cho {@code ChatFragment} rồi đóng sheet;
 * màn cha mở dialog/màn hình tương ứng.</p>
 */
public class ChatOptionsBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "chat_options_sheet";
    public static final String REQUEST_KEY = "chat_options_request";
    public static final String RESULT_ACTION = "action";
    public static final String ACTION_CANCEL_PRACTICE = "cancel_practice";
    public static final String ACTION_BLOCK = "block";
    public static final String ACTION_REPORT = "report";
    public static final String ACTION_SCHEDULE = "schedule";

    public ChatOptionsBottomSheetFragment() {
        super(R.layout.fragment_chat_options_bottom_sheet);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.row_cancel_practice)
                .setOnClickListener(v -> sendAction(ACTION_CANCEL_PRACTICE));
        view.findViewById(R.id.row_block)
                .setOnClickListener(v -> sendAction(ACTION_BLOCK));
        view.findViewById(R.id.row_report)
                .setOnClickListener(v -> sendAction(ACTION_REPORT));
        view.findViewById(R.id.row_schedule)
                .setOnClickListener(v -> sendAction(ACTION_SCHEDULE));
    }

    /** Trả hành động đã chọn về màn cha (ChatFragment) rồi đóng sheet. */
    private void sendAction(@NonNull String action) {
        Bundle result = new Bundle();
        result.putString(RESULT_ACTION, action);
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
            FrameLayout sheet = sheetDialog.findViewById(
                    com.google.android.material.R.id.design_bottom_sheet);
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
