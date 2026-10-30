package com.example.pairup.notifications;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;

/**
 * Tab Thông báo - Figma 321:1681.
 *
 * <p>Gồm tiêu đề, bộ lọc Tất cả / Chưa đọc, danh sách thông báo chia nhóm theo ngày và nút
 * ba chấm mở sheet tùy chọn (Figma 346:1519). Thông báo chưa đọc có nền xanh #3C4AA6.</p>
 *
 * <p>Danh sách loại thông báo chưa chốt nên dữ liệu là mẫu và màn hình không gọi mạng;
 * TODO: ghép API thông báo khi backend sẵn sàng.</p>
 */
public class NotificationsFragment extends Fragment {

    private NotificationAdapter adapter;
    private TextView filterAll;
    private TextView filterUnread;
    private TextView emptyView;

    public NotificationsFragment() {
        super(R.layout.fragment_notifications);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        filterAll = view.findViewById(R.id.tv_filter_all);
        filterUnread = view.findViewById(R.id.tv_filter_unread);
        emptyView = view.findViewById(R.id.tv_notifications_empty);

        RecyclerView list = view.findViewById(R.id.rv_notifications);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new NotificationAdapter(
                NotificationSampleData.notifications(requireContext()),
                new NotificationAdapter.Listener() {
                    @Override
                    public void onNotificationClick(@NonNull AppNotification notification) {
                        // TODO: mở màn hình tương ứng (đoạn chat, lời mời, hồ sơ...) khi có backend.
                        adapter.markRead(notification);
                        updateEmptyState();
                    }

                    @Override
                    public void onNotificationAction(@NonNull AppNotification notification,
                                                     @NonNull NotificationAction action) {
                        // TODO: gọi API Mời luyện lại / Chấp nhận / Từ chối khi backend sẵn sàng.
                        adapter.markRead(notification);
                        updateEmptyState();
                    }
                });
        list.setAdapter(adapter);

        filterAll.setOnClickListener(v -> showFilter(false));
        filterUnread.setOnClickListener(v -> showFilter(true));

        view.findViewById(R.id.btn_notification_options)
                .setOnClickListener(v -> showOptionsSheet());

        getParentFragmentManager().setFragmentResultListener(
                NotificationOptionsBottomSheetFragment.REQUEST_KEY,
                this,
                (requestKey, result) -> {
                    String action = result.getString(
                            NotificationOptionsBottomSheetFragment.RESULT_ACTION);
                    if (NotificationOptionsBottomSheetFragment.ACTION_MARK_ALL_READ
                            .equals(action)) {
                        adapter.markAllRead();
                        updateEmptyState();
                    }
                });

        showFilter(false);
    }

    private void showFilter(boolean unreadOnly) {
        filterAll.setSelected(!unreadOnly);
        filterUnread.setSelected(unreadOnly);
        adapter.setUnreadOnly(unreadOnly);
        emptyView.setText(unreadOnly
                ? R.string.notifications_empty_unread
                : R.string.notifications_empty);
        updateEmptyState();
    }

    private void showOptionsSheet() {
        new NotificationOptionsBottomSheetFragment()
                .show(getParentFragmentManager(), NotificationOptionsBottomSheetFragment.TAG);
    }

    private void updateEmptyState() {
        emptyView.setVisibility(adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
    }
}
