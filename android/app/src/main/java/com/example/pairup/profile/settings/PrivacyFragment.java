package com.example.pairup.profile.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.SettingsPrefs;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.Locale;

/**
 * Màn Quyền riêng tư - Figma 255:2025.
 *
 * <p>Ba công tắc quyền riêng tư lưu ngay vào {@link SettingsPrefs} và danh sách người đã chặn.
 * "Bỏ chặn" mở dialog xác nhận rồi xoá dòng tương ứng. TODO: đồng bộ API khi có backend.</p>
 */
public class PrivacyFragment extends Fragment {

    private static final String KEY_ONLINE = "privacy_online";
    private static final String KEY_INVITE = "privacy_invite";
    private static final String KEY_MEMORY = "privacy_memory";

    /** TODO: thay bằng danh sách người đã chặn từ API. */
    private static final String[] BLOCKED_NAMES = {"Minh", "Linh", "Bảo", "Ngọc"};

    private SharedPreferences prefs;
    private LinearLayout blockedContainer;
    private TextView blockedEmpty;

    public PrivacyFragment() {
        super(R.layout.fragment_privacy);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        prefs = SettingsPrefs.get(requireContext());

        MaterialSwitch onlineSwitch = view.findViewById(R.id.switch_online);
        MaterialSwitch inviteSwitch = view.findViewById(R.id.switch_invite);
        MaterialSwitch memorySwitch = view.findViewById(R.id.switch_memory);

        onlineSwitch.setChecked(prefs.getBoolean(KEY_ONLINE, true));
        inviteSwitch.setChecked(prefs.getBoolean(KEY_INVITE, true));
        memorySwitch.setChecked(prefs.getBoolean(KEY_MEMORY, true));

        onlineSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean(KEY_ONLINE, checked).apply());
        inviteSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean(KEY_INVITE, checked).apply());
        memorySwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean(KEY_MEMORY, checked).apply());

        blockedContainer = view.findViewById(R.id.container_blocked);
        blockedEmpty = view.findViewById(R.id.tv_blocked_empty);

        LayoutInflater inflater = getLayoutInflater();
        for (String name : BLOCKED_NAMES) {
            blockedContainer.addView(createBlockedRow(inflater, blockedContainer, name));
        }
        updateEmptyState();

        getParentFragmentManager().setFragmentResultListener(
                ConfirmUnblockDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    String name = bundle.getString(ConfirmUnblockDialogFragment.RESULT_NAME);
                    if (name != null) {
                        unblock(name);
                    }
                });
    }

    private View createBlockedRow(@NonNull LayoutInflater inflater,
                                  @NonNull ViewGroup parent,
                                  @NonNull String name) {
        View row = inflater.inflate(R.layout.item_blocked_person, parent, false);
        row.setTag(name);

        TextView avatar = row.findViewById(R.id.tv_blocked_avatar);
        avatar.setText(name.substring(0, 1).toUpperCase(Locale.getDefault()));

        TextView label = row.findViewById(R.id.tv_blocked_name);
        label.setText(name);

        row.findViewById(R.id.btn_unblock).setOnClickListener(v -> showUnblockDialog(name));
        return row;
    }

    private void showUnblockDialog(@NonNull String name) {
        if (getParentFragmentManager().isStateSaved()
                || getParentFragmentManager().findFragmentByTag(ConfirmUnblockDialogFragment.TAG) != null) {
            return;
        }
        ConfirmUnblockDialogFragment.newInstance(name)
                .show(getParentFragmentManager(), ConfirmUnblockDialogFragment.TAG);
    }

    private void unblock(@NonNull String name) {
        for (int i = 0; i < blockedContainer.getChildCount(); i++) {
            View row = blockedContainer.getChildAt(i);
            if (name.equals(row.getTag())) {
                blockedContainer.removeViewAt(i);
                break;
            }
        }
        // TODO: gọi API bỏ chặn khi có backend.
        Toast.makeText(requireContext(),
                getString(R.string.privacy_unblocked, name), Toast.LENGTH_SHORT).show();
        updateEmptyState();
    }

    private void updateEmptyState() {
        blockedEmpty.setVisibility(
                blockedContainer.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }
}
