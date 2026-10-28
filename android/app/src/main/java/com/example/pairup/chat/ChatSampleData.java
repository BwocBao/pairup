package com.example.pairup.chat;

import android.content.Context;

import androidx.annotation.NonNull;

import com.example.pairup.R;
import java.util.Arrays;
import java.util.List;

/**
 * Dữ liệu mẫu của tab Tin nhắn, dùng chung cho danh sách chat và màn Tìm chat.
 *
 * <p>Chỉ là dữ liệu theo Figma; sẽ thay bằng {@code GET /api/conversations}
 * và dải người online khi backend sẵn sàng.</p>
 */
final class ChatSampleData {

    private ChatSampleData() {
    }

    /** Người đang online: Hana dùng ảnh, Anna dùng avatar gradient + chữ cái. */
    @NonNull
    static List<ChatUser> onlineUsers() {
        return Arrays.asList(
                new ChatUser("Hana", R.drawable.img_profile_avatar, null),
                new ChatUser("Anna", 0, "A"));
    }

    /** Bốn cuộc trò chuyện gần đây - Figma 363:1886, 363:1988, 363:1989, 363:1997. */
    @NonNull
    static List<ChatConversation> conversations(@NonNull Context context) {
        return Arrays.asList(
                new ChatConversation(
                        "Hana",
                        context.getString(R.string.chat_new_messages),
                        context.getString(R.string.chat_time_20_15),
                        R.drawable.img_profile_avatar,
                        null,
                        true,
                        true),
                new ChatConversation(
                        "Khoa",
                        context.getString(R.string.chat_preview_see_you),
                        context.getString(R.string.chat_time_yesterday),
                        0,
                        "K",
                        false,
                        false),
                new ChatConversation(
                        "Linh",
                        context.getString(R.string.chat_preview_you_see_there),
                        context.getString(R.string.chat_date_05_10),
                        0,
                        "L",
                        false,
                        false),
                new ChatConversation(
                        "Anna",
                        context.getString(R.string.chat_preview_you_hi_anna),
                        context.getString(R.string.chat_date_01_10),
                        R.drawable.img_profile_avatar,
                        null,
                        false,
                        false));
    }

    /**
     * Nội dung đoạn chat mẫu - Figma 361:1763.
     *
     * <p>Tin nhắn tiếng Anh có bản dịch tiếng Việt; tin đầu tiên mở sẵn bản dịch,
     * tin thứ hai chỉ hiện nút "Dịch" như trong Figma.</p>
     */
    @NonNull
    static List<ChatMessage> messages(@NonNull Context context) {
        return Arrays.asList(
                ChatMessage.date(context.getString(R.string.chat_thread_today)),
                ChatMessage.incoming(
                        "Hi! Are you free tomorrow?",
                        "Bạn rảnh ngày mai không?",
                        true),
                ChatMessage.outgoing("Yes! Let’s practice at 9 p.m"),
                ChatMessage.incoming(
                        "See you tomorrow!",
                        "Hẹn mai gặp lại nhé!",
                        false),
                ChatMessage.incoming(".....", null, false),
                ChatMessage.typing(context.getString(R.string.chat_thread_typing)),
                ChatMessage.appointment());
    }
}
