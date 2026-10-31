package com.example.pairup.notifications;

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
import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.data.SettingsSync;
import com.example.pairup.profile.settings.SyncedSwitch;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Sheet tùy chọn thông báo - Figma 346:1519 (Frame 233).
 *
 * <p>Hai hàng: "Đánh dấu tất cả đã đọc" gửi {@link #ACTION_MARK_ALL_READ} về
 * {@code NotificationsFragment}; "Bật thông báo khi không mở app" tạm thời chưa có hành động
 * vì nhóm chưa thống nhất nghĩa và cách xử lý.</p>
 */
public class NotificationOptionsBottomSheetFragment extends BottomSheetDialogFragment {

    public static final String TAG = "notification_options_sheet";
    public static final String REQUEST_KEY = "notification_options_request";
    public static final String RESULT_ACTION = "action";
    public static final String ACTION_MARK_ALL_READ = "mark_all_read";

    public NotificationOptionsBottomSheetFragment() {
        super(R.layout.fragment_notification_options_bottom_sheet);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.row_mark_all_read).setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putString(RESULT_ACTION, ACTION_MARK_ALL_READ);
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
            dismiss();
        });

        // "Bật thông báo khi không mở app" = cài đặt pushEnabled trên server (tin nhắn mới, kết bạn khi app đóng; cuộc gọi đến luôn đổ chuông).
        SyncedSwitch.bind(view.findViewById(R.id.switch_push),
                SettingsPrefs.get(requireContext()).getBoolean(SettingsPrefs.KEY_PUSH_ENABLED, true),
                new SettingsSync(requireContext(), new ProfileRepository()), (r, v) -> r.pushEnabled = v);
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
