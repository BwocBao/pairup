package com.example.pairup.profile.devices;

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
import androidx.appcompat.widget.AppCompatButton;
import androidx.fragment.app.DialogFragment;
import com.example.pairup.R;

/**
 * Dialog xác nhận đăng xuất thiết bị.
 *
 * <p>Dùng chung khung "Warning text" 390x340 của Figma cho 2 trường hợp:</p>
 * <ul>
 *     <li>{@code 179:285} - "Warning text - deviceLogout": đăng xuất khỏi một thiết bị.</li>
 *     <li>{@code 232:697} - "Warning text - allDeviceLogout": đăng xuất khỏi tất cả thiết bị.</li>
 * </ul>
 *
 * <p>Vì 3 frame (kể cả {@code 192:314} của dialog đăng xuất tài khoản) trùng khung, dialog
 * tái sử dụng {@code dialog_logout.xml}; tiêu đề / nội dung / nhãn nút truyền qua arguments.</p>
 *
 * <p>Kết quả trả về fragment đã mở dialog qua {@code FragmentResultListener} với khoá
 * {@link #RESULT_KEY}. {@link #RESULT_DEVICE_ID} = null nghĩa là "tất cả thiết bị".</p>
 */
public class ConfirmLogoutDialogFragment extends DialogFragment {

    public static final String TAG = "confirm_logout";

    /** Khoá fragment result trả về fragment cha. */
    public static final String RESULT_KEY = "confirm_logout_result";
    /** Id thiết bị được xác nhận đăng xuất; null = đăng xuất tất cả. */
    public static final String RESULT_DEVICE_ID = "device_id";

    private static final String ARG_TITLE = "title";
    private static final String ARG_MESSAGE = "message";
    private static final String ARG_CONFIRM = "confirm";
    private static final String ARG_DEVICE_ID = "arg_device_id";

    /** Khung Figma 390x340 quy đổi sang 360dp (hệ số 0.857). */
    private static final int DIALOG_WIDTH_DP = 334;

    public ConfirmLogoutDialogFragment() {
        super(R.layout.dialog_logout);
    }

    /**
     * @param deviceId null nếu là đăng xuất khỏi tất cả các thiết bị khác.
     */
    public static ConfirmLogoutDialogFragment newInstance(@Nullable String deviceId,
                                                          @StringRes int title,
                                                          @StringRes int message,
                                                          @StringRes int confirmLabel) {
        Bundle args = new Bundle();
        args.putString(ARG_DEVICE_ID, deviceId);
        args.putInt(ARG_TITLE, title);
        args.putInt(ARG_MESSAGE, message);
        args.putInt(ARG_CONFIRM, confirmLabel);

        ConfirmLogoutDialogFragment dialog = new ConfirmLogoutDialogFragment();
        dialog.setArguments(args);
        return dialog;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = requireArguments();
        ((TextView) view.findViewById(R.id.tvLogoutTitle)).setText(args.getInt(ARG_TITLE));
        ((TextView) view.findViewById(R.id.tvLogoutMessage)).setText(args.getInt(ARG_MESSAGE));

        AppCompatButton confirmButton = view.findViewById(R.id.btnLogoutConfirm);
        confirmButton.setText(args.getInt(ARG_CONFIRM));

        view.findViewById(R.id.btnLogoutCancel).setOnClickListener(v -> dismiss());
        confirmButton.setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putString(RESULT_DEVICE_ID, args.getString(ARG_DEVICE_ID));
            getParentFragmentManager().setFragmentResult(RESULT_KEY, result);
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
