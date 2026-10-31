package com.example.pairup.profile.settings;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.fragment.app.DialogFragment;
import com.example.pairup.R;
import com.example.pairup.auth.login.LoginActivity;
import com.example.pairup.data.AuthRepository;

/**
 * Dialog xác nhận đăng xuất - Figma 192:314.
 *
 * <p>Nút Hủy đóng dialog. Nút Đăng xuất gọi server thu hồi phiên, xoá token trên máy rồi
 * mở lại màn đăng nhập và xoá toàn bộ back stack của màn hình chính.</p>
 */
public class LogoutDialogFragment extends DialogFragment {

    public static final String TAG = "logout_confirm";

    /** Khung Figma 390x340 quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 334;

    private AppCompatButton confirmButton;
    private boolean loggingOut;

    public LogoutDialogFragment() {
        super(R.layout.dialog_logout);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btnLogoutCancel).setOnClickListener(v -> dismiss());
        confirmButton = view.findViewById(R.id.btnLogoutConfirm);
        confirmButton.setOnClickListener(v -> logout());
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

    /**
     * Đăng xuất máy này: báo server thu hồi phiên, xóa token trên máy (luôn xóa dù mạng lỗi, xem AuthRepository.logout), rồi mở màn đăng nhập
     * và xóa mọi màn đang mở. Dùng context của Application vì dialog có thể đã bị hủy khi lời gọi mạng trả về (xoay màn hình).
     */
    private void logout() {
        Context context = getContext();
        if (context == null || loggingOut) {
            return;
        }
        loggingOut = true;
        confirmButton.setEnabled(false);
        confirmButton.setText(R.string.logout_logging_out);

        Context appContext = context.getApplicationContext();
        new AuthRepository().logout(new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                Intent intent = new Intent(appContext, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                appContext.startActivity(intent);
            }

            @Override
            public void onError(String message) {
                // logout luôn báo thành công nên nhánh này không xảy ra
            }
        });
    }
}
