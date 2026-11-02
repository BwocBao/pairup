package com.example.pairup.notifications;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.call.CallController;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRepository;
import com.example.pairup.main.MainActivity;
import com.example.pairup.network.ApiModels.Conversation;

/**
 * Tab Thông báo - Figma 321:1681.
 *
 * <p>Gồm tiêu đề, bộ lọc Tất cả / Chưa đọc, danh sách thông báo chia nhóm theo ngày và nút
 * ba chấm mở sheet tùy chọn (Figma 346:1519). Thông báo chưa đọc có nền xanh #3C4AA6.</p>
 *
 * <p>Dữ liệu thật từ server ({@link NotificationsViewModel}): bốn loại hiện có là lời mời kết bạn, được chấp nhận, bị từ chối và cuộc gọi nhỡ.
 * Chạm một thẻ là đánh dấu đã đọc và mở đoạn chat với người đó; "Chấp nhận" và "Từ chối" trả lời lời mời kết bạn ngay trên thẻ. Tin nhắn
 * mới KHÔNG nằm ở đây (chỉ có thông báo đẩy và màn Tin nhắn). "Mời luyện lại" gọi video luôn cho người đó (xem {@link #callBack}).</p>
 */
public class NotificationsFragment extends Fragment {

    private NotificationsViewModel viewModel;
    private NotificationAdapter adapter;
    private TextView filterAll;
    private TextView filterUnread;
    private TextView emptyView;
    private RecyclerView list;

    public NotificationsFragment() {
        super(R.layout.fragment_notifications);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(this).get(NotificationsViewModel.class);

        filterAll = view.findViewById(R.id.tv_filter_all);
        filterUnread = view.findViewById(R.id.tv_filter_unread);
        emptyView = view.findViewById(R.id.tv_notifications_empty);

        list = view.findViewById(R.id.rv_notifications);
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        list.setLayoutManager(layoutManager);
        adapter = new NotificationAdapter(new NotificationAdapter.Listener() {
            @Override
            public void onNotificationClick(@NonNull AppNotification notification) {
                viewModel.markRead(notification);
                openChat(notification);
            }

            @Override
            public void onNotificationAction(@NonNull AppNotification notification,
                                             @NonNull NotificationAction action) {
                switch (action.style) {
                    case ACCEPT:
                        viewModel.acceptFriend(notification);
                        break;
                    case DECLINE:
                        viewModel.declineFriend(notification);
                        break;
                    default:
                        // "Mời luyện lại": gọi video lại cho người đó
                        viewModel.markRead(notification);
                        callBack(notification);
                        break;
                }
            }
        });
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // kéo xuống gần cuối thì tải trang cũ hơn
                if (dy > 0 && layoutManager.findLastVisibleItemPosition() >= adapter.getItemCount() - 3) {
                    viewModel.loadMore();
                }
            }
        });

        filterAll.setOnClickListener(v -> showFilter(false));
        filterUnread.setOnClickListener(v -> showFilter(true));
        view.findViewById(R.id.btn_notification_options)
                .setOnClickListener(v -> showOptionsSheet());
        getParentFragmentManager().setFragmentResultListener(
                NotificationOptionsBottomSheetFragment.REQUEST_KEY,
                getViewLifecycleOwner(),
                (requestKey, result) -> {
                    String action = result.getString(
                            NotificationOptionsBottomSheetFragment.RESULT_ACTION);
                    if (NotificationOptionsBottomSheetFragment.ACTION_MARK_ALL_READ
                            .equals(action)) {
                        viewModel.markAllRead();
                    }
                });

        viewModel.getItems().observe(getViewLifecycleOwner(), items -> {
            adapter.setNotifications(items);
            updateEmptyState();
        });
        viewModel.getLoaded().observe(getViewLifecycleOwner(), loaded -> updateEmptyState());
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });

        showFilter(viewModel.isUnreadOnly());
    }

    @Override
    public void onStart() {
        super.onStart();
        // quay lại tab: có thể đã có thông báo mới hoặc đã xử lý ở màn khác
        if (viewModel != null) {
            viewModel.refresh();
        }
    }

    private void showFilter(boolean unreadOnly) {
        filterAll.setSelected(!unreadOnly);
        filterUnread.setSelected(unreadOnly);
        viewModel.setUnreadOnly(unreadOnly);
        emptyView.setText(unreadOnly
                ? R.string.notifications_empty_unread
                : R.string.notifications_empty);
        updateEmptyState();
    }

    private void showOptionsSheet() {
        new NotificationOptionsBottomSheetFragment()
                .show(getParentFragmentManager(), NotificationOptionsBottomSheetFragment.TAG);
    }

    /** Hiện câu "chưa có thông báo" khi đã tải xong mà danh sách rỗng. */
    private void updateEmptyState() {
        boolean loaded = Boolean.TRUE.equals(viewModel.getLoaded().getValue());
        emptyView.setVisibility(loaded && adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
    }

    /**
     * Gọi video lại cho người của thông báo. Đang có cuộc gọi thì chỉ đưa về màn gọi (CallController chỉ cho một cuộc tại một thời điểm);
     * thiếu cuộc trò chuyện hoặc người gọi (họ đã xóa tài khoản) thì mở đoạn chat như trước. MainActivity tự mở màn gọi khi cuộc gọi bắt đầu.
     */
    private void callBack(@NonNull AppNotification notification) {
        CallController calls = CallController.get();
        if (calls.isActive()) {
            NavHostFragment.findNavController(this).navigate(R.id.callFragment);
            return;
        }
        if (notification.conversationId == null || notification.actorId == 0) {
            openChat(notification);
            return;
        }
        long conversationId = notification.conversationId;
        ((MainActivity) requireActivity()).withCallPermissions(() ->
                calls.start(conversationId, notification.actorId, notification.actor, notification.avatarUrl));
    }

    /** Mở đoạn chat của thông báo (nếu có cuộc trò chuyện liên quan), kèm đủ tên, ảnh và trạng thái chặn lấy từ server. */
    private void openChat(@NonNull AppNotification notification) {
        if (notification.conversationId == null) {
            return;
        }
        new ChatRepository().conversation(notification.conversationId, new AuthRepository.Callback<Conversation>() {
            @Override
            public void onSuccess(Conversation c) {
                if (!isAdded()) {
                    return;
                }
                Bundle args = ChatFragment.argsFor(c.id, c.peer == null ? 0 : c.peer.id,
                        c.peer == null || c.peer.displayName == null ? notification.actor : c.peer.displayName,
                        c.peer == null ? null : c.peer.avatarUrl,
                        c.blockStatus == null ? "NONE" : c.blockStatus);
                NavHostFragment.findNavController(NotificationsFragment.this).navigate(R.id.action_notifications_to_chat, args);
            }

            @Override
            public void onError(String message) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }
}
