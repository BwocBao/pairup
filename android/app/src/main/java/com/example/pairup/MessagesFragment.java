package com.example.pairup;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Arrays;
import java.util.List;

/**
 * Tab Tin nhắn - Figma "Chat" (2090:2289).
 *
 * <p>Trang gồm: tiêu đề, ô tìm kiếm bạn bè, dải người đang online (RecyclerView ngang)
 * và danh sách trò chuyện gần đây (RecyclerView dọc). Cả hai nằm trong NestedScrollView
 * của {@code fragment_chat} nên cả trang cuộn như một khối.</p>
 *
 * <p>Dữ liệu bên dưới là dữ liệu mẫu theo Figma; sẽ thay bằng API khi có backend.</p>
 */
public class MessagesFragment extends Fragment {

    public MessagesFragment() {
        super(R.layout.fragment_chat);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RecyclerView onlineUsers = view.findViewById(R.id.rv_online_users);
        onlineUsers.setLayoutManager(new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false));
        onlineUsers.setAdapter(new OnlineUserAdapter(buildOnlineUsers(), user -> {
            // TODO: mở hồ sơ / bắt đầu trò chuyện với người này khi có API.
        }));

        RecyclerView conversations = view.findViewById(R.id.rv_conversations);
        conversations.setLayoutManager(new LinearLayoutManager(requireContext()));
        conversations.setAdapter(new ConversationAdapter(buildConversations(), conversation -> {
            // TODO: mở màn trò chuyện chi tiết khi có màn hình chat.
        }));

        // TODO: lọc hai danh sách theo nội dung ô tìm kiếm khi có API tìm bạn bè.
    }

    /** Người đang online: Hana dùng ảnh, Anna dùng avatar gradient + chữ cái. */
    private List<ChatUser> buildOnlineUsers() {
        return Arrays.asList(
                new ChatUser("Hana", R.drawable.img_profile_avatar, null),
                new ChatUser("Anna", 0, "A"));
    }

    /** Bốn cuộc trò chuyện gần đây - Figma 363:1886, 363:1988, 363:1989, 363:1997. */
    private List<ChatConversation> buildConversations() {
        return Arrays.asList(
                new ChatConversation(
                        "Hana",
                        getString(R.string.chat_new_messages),
                        getString(R.string.chat_time_20_15),
                        R.drawable.img_profile_avatar,
                        null,
                        true,
                        true),
                new ChatConversation(
                        "Khoa",
                        getString(R.string.chat_preview_see_you),
                        getString(R.string.chat_time_yesterday),
                        0,
                        "K",
                        false,
                        false),
                new ChatConversation(
                        "Linh",
                        getString(R.string.chat_preview_you_see_there),
                        getString(R.string.chat_date_05_10),
                        0,
                        "L",
                        false,
                        false),
                new ChatConversation(
                        "Anna",
                        getString(R.string.chat_preview_you_hi_anna),
                        getString(R.string.chat_date_01_10),
                        R.drawable.img_profile_avatar,
                        null,
                        false,
                        false));
    }
}
