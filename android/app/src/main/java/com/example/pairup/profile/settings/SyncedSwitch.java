package com.example.pairup.profile.settings;

import android.content.Context;
import android.widget.CompoundButton;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.SettingsSync;
import com.example.pairup.network.ApiModels.Settings;
import com.example.pairup.network.ApiModels.UpdateSettingsRequest;

/**
 * Gắn một công tắc (MaterialSwitch) với MỘT trường cài đặt trên server: người dùng gạt thì gửi lên ngay; server từ chối hoặc mất mạng
 * thì công tắc tự gạt lại như cũ và báo lỗi (để màn hình không hiện một trạng thái mà server chưa lưu).
 */
public final class SyncedSwitch {

    /** Đặt giá trị của công tắc này vào đúng trường của yêu cầu cập nhật. */
    public interface Field {
        void set(UpdateSettingsRequest request, boolean value);
    }

    private SyncedSwitch() {
    }

    public static void bind(@NonNull CompoundButton view, boolean initial, @NonNull SettingsSync sync, @NonNull Field field) {
        view.setChecked(initial);
        boolean[] reverting = {false};                       // đang tự gạt lại: không gửi lên server lần nữa
        Context context = view.getContext().getApplicationContext();
        view.setOnCheckedChangeListener((button, checked) -> {
            if (reverting[0]) {
                return;
            }
            UpdateSettingsRequest request = new UpdateSettingsRequest();
            field.set(request, checked);
            sync.push(request, new AuthRepository.Callback<Settings>() {
                @Override
                public void onSuccess(Settings data) {
                    // đã lưu, công tắc đang đúng trạng thái
                }

                @Override
                public void onError(String message) {
                    reverting[0] = true;
                    button.setChecked(!checked);
                    reverting[0] = false;
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show();
                }
            });
        });
    }
}
