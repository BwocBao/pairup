package com.example.pairup.auth.forgot;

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
 * Dialog xác nhận đổi mật khẩu thành công (Figma 62:339).
 *
 * <p>Chỉ đóng được bằng nút OK, sau đó quay về màn hình đăng nhập.</p>
 */
public class ResetPasswordSuccessDialogFragment extends DialogFragment {

    /**
     * Key báo cho màn đang mở dialog biết người dùng đã bấm OK.
     * Màn Đổi mật khẩu trong Cài đặt dùng key này để quay lại màn trước.
     */
    public static final String RESULT_KEY = "reset_password_success_confirmed";

    public ResetPasswordSuccessDialogFragment() {
        super(R.layout.dialog_reset_password_success);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        setCancelable(false);
        view.findViewById(R.id.btnDialogOk).setOnClickListener(v -> confirmAndClose());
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
        int width = Math.round(320 * getResources().getDisplayMetrics().density);
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void confirmAndClose() {
        ForgotPasswordActivity activity = getActivity() instanceof ForgotPasswordActivity
                ? (ForgotPasswordActivity) getActivity()
                : null;

        Bundle result = new Bundle();
        result.putBoolean(RESULT_KEY, true);
        getParentFragmentManager().setFragmentResult(RESULT_KEY, result);

        dismissAllowingStateLoss();

        // Luồng quên mật khẩu (Activity) quay về màn đăng nhập sau khi xác nhận.
        if (activity != null) {
            activity.onResetPasswordConfirmed();
        }
    }
}
