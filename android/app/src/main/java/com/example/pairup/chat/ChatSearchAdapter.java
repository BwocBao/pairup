package com.example.pairup.chat;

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
 * Adapter cho danh sách kết quả của màn Tìm chat.
 * Item: avatar + tên + tin nhắn cuối + thời gian - Figma 365:1977.
 */
public class ChatSearchAdapter extends ListAdapter<ChatConversation, ChatSearchAdapter.ResultViewHolder> {

    public interface OnResultClickListener {
        void onResultClick(@NonNull ChatConversation conversation);
    }

    private static final DiffUtil.ItemCallback<ChatConversation> DIFF =
            new DiffUtil.ItemCallback<ChatConversation>() {
                @Override
                public boolean areItemsTheSame(@NonNull ChatConversation oldItem,
                                               @NonNull ChatConversation newItem) {
                    // Cùng một đối tượng trong danh sách đã tải.
                    return oldItem == newItem;
                }

                @Override
                public boolean areContentsTheSame(@NonNull ChatConversation oldItem,
                                                  @NonNull ChatConversation newItem) {
                    return oldItem.name.equals(newItem.name)
                            && oldItem.preview.equals(newItem.preview)
                            && oldItem.time.equals(newItem.time)
                            && oldItem.avatarRes == newItem.avatarRes
                            && oldItem.unread == newItem.unread
                            && oldItem.online == newItem.online;
                }
            };

    private final OnResultClickListener listener;

    public ChatSearchAdapter(@NonNull OnResultClickListener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public ResultViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chat_search_result, parent, false);
        return new ResultViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ResultViewHolder holder, int position) {
        holder.bind(getItem(position), listener);
    }

    static class ResultViewHolder extends RecyclerView.ViewHolder {

        private final TextView name;
        private final TextView preview;
        private final TextView time;

        ResultViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tv_chat_name);
            preview = itemView.findViewById(R.id.tv_chat_preview);
            time = itemView.findViewById(R.id.tv_chat_time);
        }

        void bind(@NonNull ChatConversation conversation,
                  @NonNull OnResultClickListener listener) {
            name.setText(conversation.name);
            preview.setText(conversation.preview);
            time.setText(conversation.time);

            ChatAvatar.bind(itemView, conversation.avatarRes, conversation.avatarLetter);
            itemView.setOnClickListener(v -> listener.onResultClick(conversation));
        }
    }
}
