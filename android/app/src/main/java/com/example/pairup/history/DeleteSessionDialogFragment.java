package com.example.pairup.history;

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
 * Dialog xác nhận xoá một buổi luyện trong Lịch sử luyện tập - Figma 309:1572.
 *
 * <p>Dựng sẵn giao diện theo frame thiết kế: icon cảnh báo của frame "Warning text"
 * ({@code 192:314}) thay cho icon thùng rác, hai nút Hủy / Xóa. Nút Hủy đóng dialog;
 * nút Xóa trả kết quả qua {@link #REQUEST_KEY} để màn gọi tự xoá (chưa nối vì backend
 * chưa có API xoá buổi luyện).</p>
 */
public class DeleteSessionDialogFragment extends DialogFragment {

    public static final String TAG = "delete_session_confirm";

    /** Khoá fragment result báo màn Lịch sử biết người dùng đã xác nhận xoá. */
    public static final String REQUEST_KEY = "delete_session";
    /** Id buổi luyện được truyền vào và trả lại trong kết quả. */
    public static final String ARG_SESSION_ID = "sessionId";
    /** {@code true} khi người dùng bấm "Xóa". */
    public static final String RESULT_CONFIRM = "confirmed";

    /** Khung Figma 390x340 quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 334;

    public DeleteSessionDialogFragment() {
        super(R.layout.dialog_delete_session);
    }

    /** Mở dialog cho một buổi luyện cụ thể. */
    public static DeleteSessionDialogFragment newInstance(long sessionId) {
        Bundle args = new Bundle();
        args.putLong(ARG_SESSION_ID, sessionId);
        DeleteSessionDialogFragment dialog = new DeleteSessionDialogFragment();
        dialog.setArguments(args);
        return dialog;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btnDeleteSessionCancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btnDeleteSessionConfirm).setOnClickListener(v -> {
            Bundle result = new Bundle();
            Bundle args = getArguments();
            if (args != null) {
                result.putLong(ARG_SESSION_ID, args.getLong(ARG_SESSION_ID));
            }
            result.putBoolean(RESULT_CONFIRM, true);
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
