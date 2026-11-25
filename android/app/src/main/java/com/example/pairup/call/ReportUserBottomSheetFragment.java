package com.example.pairup.call;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRepository;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Bottom sheet Báo cáo - Figma 393:2412. Mở từ cuộc gọi, phòng ghép cặp, màn kết thúc ghép cặp và đoạn chat.
 *
 * <p>Chọn một trong bốn lý do (đổi viền để thấy lý do đang chọn), có thể nhập
 * mô tả thêm rồi gửi lên POST /api/reports theo cuộc trò chuyện. Server chỉ lưu lại
 * (chưa có trang quản trị), không tự chặn và không báo cho người kia.</p>
 */
public class ReportUserBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "call_report_sheet";

    private static final String ARG_NAME = "name";
    private static final String ARG_CONVERSATION_ID = "conversationId";
    private static final int[] REASON_ROW_IDS = {
            R.id.row_call_report_abusive,
            R.id.row_call_report_harassment,
            R.id.row_call_report_spam,
            R.id.row_call_report_other
    };

    private String conversationName = "";
    private int selectedReasonId = View.NO_ID;

    public static ReportUserBottomSheetFragment newInstance(@NonNull String name, long conversationId) {
        ReportUserBottomSheetFragment fragment = new ReportUserBottomSheetFragment();
        Bundle args = new Bundle();
        args.putString(ARG_NAME, name);
        args.putLong(ARG_CONVERSATION_ID, conversationId);
        fragment.setArguments(args);
        return fragment;
    }

    public ReportUserBottomSheetFragment() {
        super(R.layout.fragment_call_report_bottom_sheet);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        conversationName = args != null ? args.getString(ARG_NAME, "") : "";

        ((TextView) view.findViewById(R.id.tv_call_report_title))
                .setText(getString(R.string.call_report_title, conversationName));

        for (int rowId : REASON_ROW_IDS) {
            view.findViewById(rowId).setOnClickListener(v -> selectReason(rowId));
        }

        view.findViewById(R.id.btn_call_report_submit)
                .setOnClickListener(v -> submit(view));
    }

    private void selectReason(int rowId) {
        View view = getView();
        if (view == null) {
            return;
        }
        selectedReasonId = rowId;
        for (int id : REASON_ROW_IDS) {
            view.findViewById(id).setSelected(id == rowId);
        }
    }

    private void submit(@NonNull View view) {
        if (selectedReasonId == View.NO_ID) {
            Toast.makeText(requireContext(),
                            R.string.call_report_reason_required,
                            Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        Bundle args = getArguments();
        long conversationId = args != null ? args.getLong(ARG_CONVERSATION_ID, 0) : 0;
        String description = ((TextView) view.findViewById(R.id.et_call_report_description)).getText().toString().trim();
        // Sheet có thể đóng trước khi server trả lời, nên giữ context ứng dụng để báo kết quả.
        android.content.Context app = requireContext().getApplicationContext();
        String name = conversationName;
        view.findViewById(R.id.btn_call_report_submit).setEnabled(false);
        new ChatRepository().report(conversationId, reasonFor(selectedReasonId), description.isEmpty() ? null : description,
                new AuthRepository.Callback<Void>() {
                    @Override
                    public void onSuccess(Void data) {
                        Toast.makeText(app, app.getString(R.string.call_report_sent, name), Toast.LENGTH_SHORT).show();
                        if (isAdded()) {
                            dismiss();
                        }
                    }

                    @Override
                    public void onError(String message) {
                        Toast.makeText(app, message, Toast.LENGTH_SHORT).show();
                        View root = getView();
                        if (root != null) {
                            root.findViewById(R.id.btn_call_report_submit).setEnabled(true);
                        }
                    }
                });
    }

    /** Lý do trên giao diện -> mã lý do của server. */
    private static String reasonFor(int rowId) {
        if (rowId == R.id.row_call_report_abusive) {
            return "INSULT";
        } else if (rowId == R.id.row_call_report_harassment) {
            return "HARASSMENT";
        } else if (rowId == R.id.row_call_report_spam) {
            return "SPAM";
        }
        return "OTHER";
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
