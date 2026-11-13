package com.example.pairup.ai;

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
 * Dialog xác nhận thoát buổi luyện - Figma 421:3755.
 *
 * <p>"Tiếp tục làm" đóng dialog; "Thoát" gửi kết quả {@link #REQUEST_KEY} để màn luyện
 * lưu buổi luyện và mở màn kết quả.</p>
 */
public class FinishPracticeDialogFragment extends DialogFragment {

    public static final String TAG = "finish_practice_confirm";
    public static final String REQUEST_KEY = "finish_practice";
    public static final String RESULT_EXIT = "exit";

    /** Khung Figma 390px quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 334;

    public FinishPracticeDialogFragment() {
        super(R.layout.dialog_finish_practice);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        view.findViewById(R.id.btn_continue).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btn_exit).setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putBoolean(RESULT_EXIT, true);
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
