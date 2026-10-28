package com.example.pairup.profile.support;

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
import androidx.annotation.StringRes;
import androidx.fragment.app.DialogFragment;
import com.example.pairup.R;

/**
 * Dialog xác nhận đã gửi góp ý / báo lỗi.
 *
 * <p>Tái sử dụng layout dialog thành công sẵn có ({@code dialog_reset_password_success.xml},
 * cùng khung 62:339) và truyền tiêu đề / nội dung qua arguments. Bấm "Đã hiểu" thì trả kết
 * quả về {@link FeedbackFragment} để quay lại màn Trợ giúp.</p>
 */
public class FeedbackSuccessDialogFragment extends DialogFragment {

    public static final String TAG = "feedback_sent";

    /** Khoá fragment result báo cho màn Gửi góp ý biết đã xác nhận xong. */
    public static final String RESULT_KEY = "feedback_sent_confirmed";

    private static final String ARG_TITLE = "title";
    private static final String ARG_MESSAGE = "message";

    private static final int DIALOG_WIDTH_DP = 320;

    public FeedbackSuccessDialogFragment() {
        super(R.layout.dialog_reset_password_success);
    }

    public static FeedbackSuccessDialogFragment newInstance(@StringRes int title,
                                                            @StringRes int message) {
        Bundle args = new Bundle();
        args.putInt(ARG_TITLE, title);
        args.putInt(ARG_MESSAGE, message);

        FeedbackSuccessDialogFragment dialog = new FeedbackSuccessDialogFragment();
        dialog.setArguments(args);
        return dialog;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        setCancelable(false);

        Bundle args = requireArguments();
        ((TextView) view.findViewById(R.id.tvSuccessTitle)).setText(args.getInt(ARG_TITLE));
        ((TextView) view.findViewById(R.id.tvSuccessMessage)).setText(args.getInt(ARG_MESSAGE));

        TextView okButton = view.findViewById(R.id.btnDialogOk);
        okButton.setText(R.string.feedback_sent_ok);

        okButton.setOnClickListener(v -> {
            getParentFragmentManager().setFragmentResult(RESULT_KEY, new Bundle());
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
