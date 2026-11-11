package com.example.pairup.push;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.pairup.R;
import com.example.pairup.core.NotificationPermission;
import com.example.pairup.chat.ChatAppointment;
import com.example.pairup.chat.ChatFragment;
import com.example.pairup.main.MainActivity;

/**
 * Dựng và gỡ thông báo trên thanh trạng thái từ một {@link PushMessage}.
 *
 * <ul>
 *   <li>Tin nhắn: MỘT thông báo cho mỗi cuộc trò chuyện (tin sau cập nhật chính thông báo đó): tên người gửi + đoạn đầu tin, hoặc
 *       "N tin nhắn mới" khi có nhiều tin chưa đọc.</li>
 *   <li>Kết bạn: "X muốn kết bạn với bạn" / "X đã chấp nhận lời mời kết bạn".</li>
 *   <li>Cuộc gọi đến: thông báo ưu tiên cao, chuông lặp lại tới khi hủy hoặc hết hạn; {@code CALL_CANCEL} gỡ nó đi.</li>
 * </ul>
 *
 * <p>Chạm vào tin nhắn hoặc kết bạn mở đúng đoạn chat ({@link MainActivity#EXTRA_OPEN_CHAT}); chạm vào cuộc gọi đến mở màn trả lời
 * ({@link MainActivity#EXTRA_OPEN_CALL}), kể cả trên màn hình khóa nhờ full-screen intent.</p>
 */
public final class PushNotifier {

    static final String CHANNEL_MESSAGES = "messages";
    static final String CHANNEL_FRIENDS = "friends";
    static final String CHANNEL_CALLS = "calls_incoming";

    /** Tag riêng cho mỗi loại để mã (id) của cuộc trò chuyện và của cuộc gọi không đè nhau. */
    private static final String TAG_MESSAGE = "message";
    private static final String TAG_FRIEND = "friend";
    private static final String TAG_CALL = "call";

    private final Context context;

    public PushNotifier(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** Hiện (hoặc gỡ, với CALL_CANCEL) thông báo cho tin này. */
    public void show(@NonNull PushMessage message) {
        ensureChannels(context);
        switch (message.type()) {
            case PushMessage.MESSAGE:
                showMessage(message);
                break;
            case PushMessage.FRIEND_REQUEST:
                showFriend(message, R.string.push_friend_request);
                break;
            case PushMessage.FRIEND_ACCEPTED:
                showFriend(message, R.string.push_friend_accepted);
                break;
            case PushMessage.CALL_INVITE:
                showCall(message);
                break;
            case PushMessage.CALL_CANCEL:
                NotificationManagerCompat.from(context).cancel(TAG_CALL, callNotificationId(message.callId()));
                break;
            default:
                break;
        }
    }

    public static void cancelAll(@NonNull Context context) {
        NotificationManagerCompat.from(context).cancelAll();
    }

    /** Gỡ thông báo tin nhắn của một cuộc trò chuyện (người dùng đã mở đoạn chat đó và thấy tin rồi). Thông báo kết bạn giữ lại tới khi trả lời lời mời ({@link #cancelFriend}). */
    public static void cancelMessages(@NonNull Context context, long conversationId) {
        NotificationManagerCompat.from(context).cancel(TAG_MESSAGE, (int) conversationId);
    }

    /** Gỡ thông báo kết bạn của một cuộc trò chuyện (lời mời đã được chấp nhận hoặc từ chối). */
    public static void cancelFriend(@NonNull Context context, long conversationId) {
        NotificationManagerCompat.from(context).cancel(TAG_FRIEND, (int) conversationId);
    }

    /** Gỡ thông báo cuộc gọi đến của {@code callId} (đã hiện màn trả lời, hoặc cuộc gọi đã xong). */
    public static void cancelCall(@NonNull Context context, @NonNull String callId) {
        NotificationManagerCompat.from(context).cancel(TAG_CALL, callNotificationId(callId));
    }

    /** Mã thông báo của một cuộc gọi, suy ra từ callId để CALL_CANCEL tìm đúng thông báo của CALL_INVITE. */
    static int callNotificationId(@NonNull String callId) {
        return callId.hashCode();
    }

    private void showMessage(PushMessage m) {
        // nhiều tin chưa đọc: tiêu đề vẫn là tên người gửi, thân là "N tin nhắn mới" thay cho đoạn đầu của riêng tin cuối
        String body = m.unreadCount() > 1
                ? context.getString(R.string.push_message_many, m.unreadCount())
                : friendlyPreview(m.preview());
        Notification n = base(CHANNEL_MESSAGES, m)
                .setContentTitle(nameOf(m))
                .setContentText(body)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .build();
        notify(TAG_MESSAGE, (int) m.conversationId(), n);
    }

    private void showFriend(PushMessage m, int textRes) {
        Notification n = base(CHANNEL_FRIENDS, m)
                .setContentTitle(context.getString(textRes, nameOf(m)))
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .build();
        notify(TAG_FRIEND, (int) m.conversationId(), n);
    }

    private void showCall(PushMessage m) {
        NotificationCompat.Builder b = base(CHANNEL_CALLS, m)
                .setContentTitle(context.getString(R.string.push_call_title, nameOf(m)))
                .setContentText(context.getString(R.string.push_call_body))
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(openCall(m))
                .setFullScreenIntent(openCall(m), true);   // màn hình khóa: bật màn hình và hiện màn trả lời
        long remaining = m.expiresAtMillis() - System.currentTimeMillis();
        if (m.expiresAtMillis() > 0 && remaining > 0) {
            b.setTimeoutAfter(remaining);       // hết 60 giây thì tự gỡ, kể cả khi CALL_CANCEL tới trễ
        }
        Notification n = b.build();
        n.flags |= Notification.FLAG_INSISTENT; // chuông lặp lại tới khi gỡ
        notify(TAG_CALL, callNotificationId(m.callId()), n);
    }

    private NotificationCompat.Builder base(String channel, PushMessage m) {
        return new NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_pairup)
                .setAutoCancel(true)
                .setContentIntent(openChat(m));
    }

    /** Chạm vào cuộc gọi đến: mở màn trả lời (app hỏi lại server cuộc gọi còn đổ chuông không). */
    private PendingIntent openCall(PushMessage m) {
        Intent intent = new Intent(context, MainActivity.class)
                .putExtra(MainActivity.EXTRA_OPEN_CALL, m.callId())
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, callNotificationId(m.callId()), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Chạm vào thì mở đúng đoạn chat; mỗi cuộc trò chuyện một PendingIntent riêng để extras không bị dùng nhầm. */
    private PendingIntent openChat(PushMessage m) {
        Bundle chat = ChatFragment.argsFor(m.conversationId(), m.peerId(), nameOf(m), m.peerAvatar(), "NONE");
        Intent intent = new Intent(context, MainActivity.class)
                .putExtra(MainActivity.EXTRA_OPEN_CHAT, chat)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, (int) m.conversationId(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private String nameOf(PushMessage m) {
        return m.peerName().isEmpty() ? context.getString(R.string.push_unknown_name) : m.peerName();
    }

    /** Tin lịch hẹn được mã hóa trong nội dung: thay bằng câu dễ đọc trên thanh thông báo. */
    private String friendlyPreview(@NonNull String preview) {
        return ChatAppointment.parse(preview) != null
                ? context.getString(R.string.chat_appointment_push) : preview;
    }

    @SuppressLint("MissingPermission")      // đã kiểm tra quyền POST_NOTIFICATIONS qua NotificationPermission
    private void notify(String tag, int id, Notification notification) {
        // Android 13 trở lên: chưa được cấp quyền thông báo thì hệ thống bỏ qua, không cần báo lỗi. Bản cũ hơn không có quyền này (xem NotificationPermission)
        if (!NotificationPermission.isGranted(context)) {
            return;
        }
        NotificationManagerCompat.from(context).notify(tag, id, notification);
    }

    /** Tạo ba kênh thông báo (an toàn khi gọi lại). Người dùng chỉnh âm thanh từng kênh trong Cài đặt hệ thống. */
    static void ensureChannels(@NonNull Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_MESSAGES, context.getString(R.string.push_channel_messages), NotificationManager.IMPORTANCE_HIGH));
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_FRIENDS, context.getString(R.string.push_channel_friends), NotificationManager.IMPORTANCE_DEFAULT));

        NotificationChannel calls = new NotificationChannel(
                CHANNEL_CALLS, context.getString(R.string.push_channel_calls), NotificationManager.IMPORTANCE_HIGH);
        Uri ring = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        calls.setSound(ring, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
        calls.enableVibration(true);
        calls.setVibrationPattern(new long[]{0, 800, 600, 800});
        manager.createNotificationChannel(calls);
    }
}
