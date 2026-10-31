package com.example.pairup.chat;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.pairup.R;
import com.example.pairup.core.Event;

/**
 * Tab Tin nhắn - Figma "Chat" (2090:2289).
 *
 * <p>Trang gồm: tiêu đề, ô tìm kiếm bạn bè và danh sách trò chuyện gần đây (RecyclerView dọc) trong NestedScrollView nên cả trang cuộn như một
 * khối. Danh sách lấy từ server ({@link MessagesViewModel}) và tự cập nhật khi có tin mới. Dải "người đang online" của Figma đang ẨN vì server
 * chưa có trạng thái online của người khác.</p>
 */
public class MessagesFragment extends Fragment {

    private MessagesViewModel viewModel;

    public MessagesFragment() {
        super(R.layout.fragment_chat_messages);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(this).get(MessagesViewModel.class);

        RecyclerView conversations = view.findViewById(R.id.rv_conversations);
        conversations.setLayoutManager(new LinearLayoutManager(requireContext()));
        ConversationAdapter adapter = new ConversationAdapter(conversation ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_messages_to_chat, ChatFragment.argsFor(conversation)));
        conversations.setAdapter(adapter);

        View empty = view.findViewById(R.id.tv_conversations_empty);
        viewModel.getConversations().observe(getViewLifecycleOwner(), list -> {
            adapter.submitList(list);
            empty.setVisibility(Boolean.TRUE.equals(viewModel.getLoaded().getValue()) && list.isEmpty() ? View.VISIBLE : View.GONE);
        });
        viewModel.getLoaded().observe(getViewLifecycleOwner(), loaded ->
                empty.setVisibility(Boolean.TRUE.equals(loaded) && viewModel.getConversations().getValue().isEmpty() ? View.VISIBLE : View.GONE));
        viewModel.getError().observe(getViewLifecycleOwner(), event -> {
            String message = event == null ? null : event.getContentIfNotHandled();
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });

        // Ô tìm kiếm chỉ là nút mở màn Tìm chat (Figma 365:1937).
        view.findViewById(R.id.layout_chat_search).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_messages_to_search));
    }

    @Override
    public void onStart() {
        super.onStart();
        // quay lại từ một đoạn chat: số tin chưa đọc đã đổi
        if (viewModel != null) {
            viewModel.refresh();
        }
    }
}
