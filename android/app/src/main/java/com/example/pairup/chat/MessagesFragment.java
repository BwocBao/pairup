package com.example.pairup.chat;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.pairup.R;

/**
 * Tab Tin nhắn - Figma "Chat" (2090:2289).
 *
 * <p>Trang gồm: tiêu đề, ô tìm kiếm bạn bè, dải người đang online (RecyclerView ngang)
 * và danh sách trò chuyện gần đây (RecyclerView dọc). Cả hai nằm trong NestedScrollView
 * của {@code fragment_chat_messages} nên cả trang cuộn như một khối.</p>
 *
 * <p>Dữ liệu bên dưới là dữ liệu mẫu theo Figma; sẽ thay bằng API khi có backend.</p>
 */
public class MessagesFragment extends Fragment {

    public MessagesFragment() {
        super(R.layout.fragment_chat_messages);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RecyclerView onlineUsers = view.findViewById(R.id.rv_online_users);
        onlineUsers.setLayoutManager(new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false));
        onlineUsers.setAdapter(new OnlineUserAdapter(ChatSampleData.onlineUsers(), user -> {
            // TODO: mở hồ sơ / bắt đầu trò chuyện với người này khi có API.
        }));

        RecyclerView conversations = view.findViewById(R.id.rv_conversations);
        conversations.setLayoutManager(new LinearLayoutManager(requireContext()));
        conversations.setAdapter(new ConversationAdapter(
                ChatSampleData.conversations(requireContext()), conversation ->
                        NavHostFragment.findNavController(this).navigate(
                                R.id.action_messages_to_chat, ChatFragment.argsFor(conversation))));

        // Ô tìm kiếm chỉ là nút mở màn Tìm chat (Figma 365:1937).
        view.findViewById(R.id.layout_chat_search).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_messages_to_search));
    }
}
