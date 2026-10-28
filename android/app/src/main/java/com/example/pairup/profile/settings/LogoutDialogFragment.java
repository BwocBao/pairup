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
import androidx.fragment.app.DialogFragment;
import com.example.pairup.R;
import com.example.pairup.auth.login.LoginActivity;

/**
 * Dialog xác nhận đăng xuất - Figma 192:314.
 *
 * <p>Nút Hủy đóng dialog. Nút Đăng xuất xoá phiên đăng nhập (TODO: chờ backend) rồi
 * mở lại màn đăng nhập và xoá toàn bộ back stack của màn hình chính.</p>
 */
public class LogoutDialogFragment extends DialogFragment {

    public static final String TAG = "logout_confirm";

    /** Khung Figma 390x340 quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 334;

    public LogoutDialogFragment() {
        super(R.layout.dialog_logout);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btnLogoutCancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btnLogoutConfirm).setOnClickListener(v -> logout());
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

    private void logout() {
        // TODO: xoá phiên đăng nhập (token/session) ở đây khi có backend.
        Context context = getContext();
        if (context == null) {
            return;
        }

        Intent intent = new Intent(context, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);

        if (getActivity() != null) {
            getActivity().finish();
        }
    }
}
