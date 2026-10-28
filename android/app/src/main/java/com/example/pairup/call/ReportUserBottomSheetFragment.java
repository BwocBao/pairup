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
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Bottom sheet Báo cáo trong cuộc gọi - Figma 393:2412.
 *
 * <p>Chọn một trong bốn lý do (đổi viền để thấy lý do đang chọn), có thể nhập
 * mô tả thêm rồi gửi. Hiện chỉ báo bằng Toast và đóng sheet
 * (TODO: gọi API báo cáo khi backend sẵn sàng).</p>
 */
public class ReportUserBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "call_report_sheet";

    private static final String ARG_NAME = "name";
    private static final int[] REASON_ROW_IDS = {
            R.id.row_call_report_abusive,
            R.id.row_call_report_harassment,
            R.id.row_call_report_spam,
            R.id.row_call_report_other
    };

    private String conversationName = "";
    private int selectedReasonId = View.NO_ID;

    public static ReportUserBottomSheetFragment newInstance(@NonNull String name) {
        ReportUserBottomSheetFragment fragment = new ReportUserBottomSheetFragment();
        Bundle args = new Bundle();
        args.putString(ARG_NAME, name);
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
        // TODO: gửi API báo cáo kèm lý do + mô tả khi backend sẵn sàng.
        Toast.makeText(requireContext(),
                        getString(R.string.call_report_sent, conversationName),
                        Toast.LENGTH_SHORT)
                .show();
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
