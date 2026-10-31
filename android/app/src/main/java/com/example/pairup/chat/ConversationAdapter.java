package com.example.pairup.chat;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;

/**
 * Adapter cho danh sách trò chuyện gần đây của tab Tin nhắn (RecyclerView dọc).
 * Item: avatar + tên + tin nhắn cuối + thời gian - Figma 363:1886..363:1997.
 * Danh sách thay nguyên khối bằng {@link #submitList}; DiffUtil so theo mã cuộc trò chuyện nên chỉ dòng đổi mới vẽ lại.
 */
public class ConversationAdapter extends ListAdapter<ChatConversation, ConversationAdapter.ConversationViewHolder> {

    public interface OnConversationClickListener {
        void onConversationClick(@NonNull ChatConversation conversation);
    }

    private static final DiffUtil.ItemCallback<ChatConversation> DIFF = new DiffUtil.ItemCallback<ChatConversation>() {
        @Override
        public boolean areItemsTheSame(@NonNull ChatConversation oldItem, @NonNull ChatConversation newItem) {
            return oldItem.id == newItem.id;
        }

        @Override
        public boolean areContentsTheSame(@NonNull ChatConversation oldItem, @NonNull ChatConversation newItem) {
            return oldItem.sameContentAs(newItem);
        }
    };

    private final OnConversationClickListener listener;

    public ConversationAdapter(@NonNull OnConversationClickListener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public ConversationViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chat_conversation, parent, false);
        return new ConversationViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ConversationViewHolder holder, int position) {
        holder.bind(getItem(position), listener);
    }

    static class ConversationViewHolder extends RecyclerView.ViewHolder {
        private final TextView name;
        private final TextView preview;
        private final TextView time;
        private final View onlineDot;
        private final View unreadDot;

        ConversationViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tv_chat_name);
            preview = itemView.findViewById(R.id.tv_chat_preview);
            time = itemView.findViewById(R.id.tv_chat_time);
            onlineDot = itemView.findViewById(R.id.v_chat_online_dot);
            unreadDot = itemView.findViewById(R.id.v_chat_unread);
        }

        void bind(@NonNull ChatConversation conversation,
                  @NonNull OnConversationClickListener listener) {
            name.setText(conversation.name);
            preview.setText(conversation.preview);
            time.setText(conversation.time);
            // Tin nhắn chưa đọc in đậm nội dung cuối, giữ nguyên font Inter.
            preview.setTypeface(preview.getTypeface(),
                    conversation.unread ? Typeface.BOLD : Typeface.NORMAL);
            onlineDot.setVisibility(conversation.online ? View.VISIBLE : View.GONE);
            unreadDot.setVisibility(conversation.unread ? View.VISIBLE : View.GONE);
            ChatAvatar.bind(itemView, conversation.avatarUrl, conversation.name);
            itemView.setOnClickListener(v -> listener.onConversationClick(conversation));
        }
    }
}
