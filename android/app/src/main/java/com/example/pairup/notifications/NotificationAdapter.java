package com.example.pairup.notifications;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter cho danh sách thông báo - Figma 321:1681.
 *
 * <p>Danh sách hiển thị gồm tiêu đề nhóm và các thẻ thông báo. Nhóm được dựng lại mỗi khi
 * đổi bộ lọc hoặc trạng thái đã đọc để tiêu đề nhóm không bị hiện khi không còn thông báo nào.</p>
 */
public class NotificationAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onNotificationClick(@NonNull AppNotification notification);

        void onNotificationAction(@NonNull AppNotification notification,
                                  @NonNull NotificationAction action);
    }

    private static final int TYPE_SECTION = 0;
    private static final int TYPE_NOTIFICATION = 1;

    private final List<AppNotification> notifications;
    private final Listener listener;
    private final List<Row> rows = new ArrayList<>();

    private boolean unreadOnly;

    public NotificationAdapter(@NonNull List<AppNotification> notifications,
                               @NonNull Listener listener) {
        this.notifications = notifications;
        this.listener = listener;
        rebuild();
    }

    /** Lọc chỉ giữ thông báo chưa đọc; bật/tắt đều dựng lại danh sách hiển thị. */
    public void setUnreadOnly(boolean unreadOnly) {
        if (this.unreadOnly == unreadOnly) {
            return;
        }
        this.unreadOnly = unreadOnly;
        rebuild();
        notifyDataSetChanged();
    }

    /** Đánh dấu tất cả đã đọc; trả về true nếu có thay đổi. */
    public boolean markAllRead() {
        boolean changed = false;
        for (AppNotification notification : notifications) {
            if (notification.unread) {
                notification.unread = false;
                changed = true;
            }
        }
        if (changed) {
            rebuild();
            notifyDataSetChanged();
        }
        return changed;
    }

    /** Đánh dấu một thông báo đã đọc (dùng khi người dùng chạm vào thẻ). */
    public void markRead(@NonNull AppNotification notification) {
        if (!notification.unread) {
            return;
        }
        notification.unread = false;
        rebuild();
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).isSection() ? TYPE_SECTION : TYPE_NOTIFICATION;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_SECTION) {
            return new SectionViewHolder(inflater.inflate(
                    R.layout.item_notification_section, parent, false));
        }
        return new NotificationViewHolder(inflater.inflate(
                R.layout.item_notification, parent, false), listener);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (holder instanceof SectionViewHolder) {
            ((SectionViewHolder) holder).bind(row.sectionTitleRes);
        } else if (holder instanceof NotificationViewHolder && row.notification != null) {
            ((NotificationViewHolder) holder).bind(row.notification);
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private void rebuild() {
        rows.clear();
        int currentSection = 0;
        for (AppNotification notification : notifications) {
            if (unreadOnly && !notification.unread) {
                continue;
            }
            if (currentSection != notification.sectionTitleRes) {
                currentSection = notification.sectionTitleRes;
                rows.add(Row.section(currentSection));
            }
            rows.add(Row.notification(notification));
        }
    }

    /** Một dòng hiển thị: hoặc tiêu đề nhóm, hoặc một thông báo. */
    private static final class Row {

        @StringRes
        final int sectionTitleRes;

        @Nullable
        final AppNotification notification;

        private Row(@StringRes int sectionTitleRes, @Nullable AppNotification notification) {
            this.sectionTitleRes = sectionTitleRes;
            this.notification = notification;
        }

        static Row section(@StringRes int titleRes) {
            return new Row(titleRes, null);
        }

        static Row notification(@NonNull AppNotification notification) {
            return new Row(0, notification);
        }

        boolean isSection() {
            return notification == null;
        }
    }

    private static final class SectionViewHolder extends RecyclerView.ViewHolder {

        private final TextView title;

        SectionViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tv_notification_section);
        }

        void bind(@StringRes int titleRes) {
            title.setText(titleRes);
        }
    }

    private static final class NotificationViewHolder extends RecyclerView.ViewHolder {

        private final TextView title;
        private final TextView time;
        private final LinearLayout actions;
        private final View badge;
        private final ImageView badgeIcon;
        private final Listener listener;

        NotificationViewHolder(@NonNull View itemView, @NonNull Listener listener) {
            super(itemView);
            this.listener = listener;
            title = itemView.findViewById(R.id.tv_notification_title);
            time = itemView.findViewById(R.id.tv_notification_time);
            actions = itemView.findViewById(R.id.layout_notification_actions);
            badge = itemView.findViewById(R.id.layout_notification_badge);
            badgeIcon = itemView.findViewById(R.id.iv_notification_badge);
        }

        void bind(@NonNull AppNotification notification) {
            itemView.setBackgroundResource(notification.unread
                    ? R.drawable.bg_notification_card_unread
                    : R.drawable.bg_notification_card_read);

            // Tên người gửi tô #F5AE7B, phần còn lại màu trắng - Figma 329:1190.
            String text = notification.actor + " " + notification.message;
            SpannableString styled = new SpannableString(text);
            styled.setSpan(
                    new ForegroundColorSpan(ContextCompat.getColor(
                            itemView.getContext(), R.color.notif_actor)),
                    0,
                    notification.actor.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            title.setText(styled);

            time.setText(notification.time);
            time.setTextColor(ContextCompat.getColor(
                    itemView.getContext(), timeColorRes(notification.sectionTitleRes)));

            ChatAvatar.bind(itemView, notification.avatarRes, notification.avatarLetter);
            bindBadge(notification.badge);
            bindActions(notification);

            itemView.setOnClickListener(v -> listener.onNotificationClick(notification));
        }

        /** Giờ hôm nay màu đỏ, hôm qua hồng nhạt, cũ hơn xám - Figma 329:1215, 329:1269, 2148:2255. */
        @ColorRes
        private int timeColorRes(@StringRes int sectionTitleRes) {
            if (sectionTitleRes == R.string.notification_section_today) {
                return R.color.notif_time_today;
            }
            if (sectionTitleRes == R.string.notification_section_older) {
                return R.color.notif_time_older;
            }
            return R.color.notif_time_yesterday;
        }

        private void bindBadge(@NonNull AppNotification.Badge badgeType) {
            if (badgeType == AppNotification.Badge.NONE) {
                badge.setVisibility(View.GONE);
                return;
            }
            badge.setVisibility(View.VISIBLE);
            boolean missedCall = badgeType == AppNotification.Badge.MISSED_CALL;
            badge.setBackgroundResource(missedCall
                    ? R.drawable.bg_notification_badge_call
                    : R.drawable.bg_notification_badge_message);
            badgeIcon.setImageResource(missedCall
                    ? R.drawable.ic_notification_badge_call
                    : R.drawable.ic_notification_badge_message);
            badge.setContentDescription(itemView.getContext().getString(missedCall
                    ? R.string.notification_badge_missed_call
                    : R.string.notification_badge_message));
        }

        private void bindActions(@NonNull AppNotification notification) {
            actions.removeAllViews();
            if (notification.actions == null || notification.actions.isEmpty()) {
                actions.setVisibility(View.GONE);
                return;
            }
            actions.setVisibility(View.VISIBLE);

            LayoutInflater inflater = LayoutInflater.from(itemView.getContext());
            for (NotificationAction action : notification.actions) {
                View actionView = inflater.inflate(
                        R.layout.item_notification_action, actions, false);
                TextView label = actionView.findViewById(R.id.tv_notification_action);
                ImageView icon = actionView.findViewById(R.id.iv_notification_action);

                label.setText(action.labelRes);

                int backgroundRes;
                int textColorRes;
                switch (action.style) {
                    case INVITE:
                        backgroundRes = R.drawable.bg_notification_action_invite;
                        textColorRes = R.color.notif_action_invite_text;
                        break;
                    case ACCEPT:
                        backgroundRes = R.drawable.bg_notification_action_accept;
                        textColorRes = R.color.notif_action_text;
                        break;
                    default:
                        backgroundRes = R.drawable.bg_notification_action_decline;
                        textColorRes = R.color.notif_action_text;
                        break;
                }
                actionView.setBackgroundResource(backgroundRes);
                label.setTextColor(ContextCompat.getColor(
                        itemView.getContext(), textColorRes));

                if (action.iconRes != 0) {
                    icon.setImageResource(action.iconRes);
                    icon.setVisibility(View.VISIBLE);
                } else {
                    icon.setVisibility(View.GONE);
                }

                actionView.setOnClickListener(
                        v -> listener.onNotificationAction(notification, action));
                actions.addView(actionView);
            }
        }
    }
}
