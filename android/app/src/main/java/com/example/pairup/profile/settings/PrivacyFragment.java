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
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.data.SettingsSync;
import com.example.pairup.network.ApiModels.Conversation;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;
import java.util.Locale;

/**
 * Màn Quyền riêng tư - Figma 255:2025.
 *
 * <p>Ba công tắc (hiện online, nhận lời mời luyện, cho AI nhớ buổi trước) đồng bộ với server qua {@link SyncedSwitch}: gạt thì gửi lên ngay,
 * lỗi thì tự gạt lại. Danh sách "Người đã chặn" lấy từ server (các cuộc trò chuyện mình đã chặn người kia); "Bỏ chặn" mở dialog xác nhận
 * rồi gọi server và chỉ xóa dòng khi server đã bỏ chặn.</p>
 */
public class PrivacyFragment extends Fragment {

    private SharedPreferences prefs;
    private ProfileRepository repository;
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
        repository = new ProfileRepository();
        SettingsSync sync = new SettingsSync(requireContext(), repository);

        SyncedSwitch.bind(view.findViewById(R.id.switch_online),
                prefs.getBoolean(SettingsPrefs.KEY_PRIVACY_ONLINE, true), sync, (r, v) -> r.showOnline = v);
        SyncedSwitch.bind(view.findViewById(R.id.switch_invite),
                prefs.getBoolean(SettingsPrefs.KEY_PRIVACY_INVITE, true), sync, (r, v) -> r.allowInvites = v);
        view.findViewById(R.id.row_ai_memory).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_privacy_to_ai_memory));
        SyncedSwitch.bind(view.findViewById(R.id.switch_memory),
                prefs.getBoolean(SettingsPrefs.KEY_PRIVACY_MEMORY, true), sync, (r, v) -> r.aiMemoryEnabled = v);

        blockedContainer = view.findViewById(R.id.container_blocked);
        blockedEmpty = view.findViewById(R.id.tv_blocked_empty);
        updateEmptyState();
        loadBlocked();

        getParentFragmentManager().setFragmentResultListener(
                ConfirmUnblockDialogFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    long conversationId = bundle.getLong(ConfirmUnblockDialogFragment.RESULT_CONVERSATION_ID, -1);
                    String name = bundle.getString(ConfirmUnblockDialogFragment.RESULT_NAME, "");
                    if (conversationId > 0) {
                        unblock(conversationId, name);
                    }
                });
    }

    /** Tải danh sách người đã chặn từ server rồi vẽ lại. Lỗi mạng thì để danh sách trống và báo lỗi. */
    private void loadBlocked() {
        repository.blockedConversations(new AuthRepository.Callback<List<Conversation>>() {
            @Override
            public void onSuccess(List<Conversation> blocked) {
                if (!isAdded()) {
                    return;
                }
                blockedContainer.removeAllViews();
                LayoutInflater inflater = getLayoutInflater();
                for (Conversation c : blocked) {
                    String name = c.peer != null && c.peer.displayName != null ? c.peer.displayName : "?";
                    blockedContainer.addView(createBlockedRow(inflater, blockedContainer, c.id, name));
                }
                updateEmptyState();
            }

            @Override
            public void onError(String message) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private View createBlockedRow(@NonNull LayoutInflater inflater,
                                  @NonNull ViewGroup parent,
                                  long conversationId,
                                  @NonNull String name) {
        View row = inflater.inflate(R.layout.item_blocked_person, parent, false);
        row.setTag(conversationId);

        TextView avatar = row.findViewById(R.id.tv_blocked_avatar);
        avatar.setText(name.substring(0, 1).toUpperCase(Locale.getDefault()));

        TextView label = row.findViewById(R.id.tv_blocked_name);
        label.setText(name);

        row.findViewById(R.id.btn_unblock).setOnClickListener(v -> showUnblockDialog(conversationId, name));
        return row;
    }

    private void showUnblockDialog(long conversationId, @NonNull String name) {
        if (getParentFragmentManager().isStateSaved()
                || getParentFragmentManager().findFragmentByTag(ConfirmUnblockDialogFragment.TAG) != null) {
            return;
        }
        ConfirmUnblockDialogFragment.newInstance(conversationId, name)
                .show(getParentFragmentManager(), ConfirmUnblockDialogFragment.TAG);
    }

    /** Gọi server bỏ chặn; chỉ khi thành công mới xóa dòng, lỗi thì giữ dòng và báo lỗi. */
    private void unblock(long conversationId, @NonNull String name) {
        repository.unblock(conversationId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                if (!isAdded()) {
                    return;
                }
                for (int i = 0; i < blockedContainer.getChildCount(); i++) {
                    View row = blockedContainer.getChildAt(i);
                    if (Long.valueOf(conversationId).equals(row.getTag())) {
                        blockedContainer.removeViewAt(i);
                        break;
                    }
                }
                Toast.makeText(requireContext(), getString(R.string.privacy_unblocked, name), Toast.LENGTH_SHORT).show();
                updateEmptyState();
            }

            @Override
            public void onError(String message) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void updateEmptyState() {
        blockedEmpty.setVisibility(
                blockedContainer.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }
}
