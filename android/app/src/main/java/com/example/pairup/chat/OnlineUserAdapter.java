package com.example.pairup.chat;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;
import java.util.List;

/**
 * Adapter cho dải người đang online của tab Tin nhắn (RecyclerView hướng ngang).
 * Item: avatar tròn + chấm online + tên - Figma 361:1856 / 361:1863.
 */
public class OnlineUserAdapter extends RecyclerView.Adapter<OnlineUserAdapter.UserViewHolder> {

    public interface OnUserClickListener {
        void onUserClick(@NonNull ChatUser user);
    }

    private final List<ChatUser> users;
    private final OnUserClickListener listener;

    public OnlineUserAdapter(@NonNull List<ChatUser> users, @NonNull OnUserClickListener listener) {
        this.users = users;
        this.listener = listener;
    }

    @NonNull
    @Override
    public UserViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chat_online_user, parent, false);
        return new UserViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull UserViewHolder holder, int position) {
        holder.bind(users.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return users.size();
    }

    static class UserViewHolder extends RecyclerView.ViewHolder {

        private final TextView name;

        UserViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tv_chat_user_name);
        }

        void bind(@NonNull ChatUser user, @NonNull OnUserClickListener listener) {
            name.setText(user.name);
            ChatAvatar.bind(itemView, user.avatarRes, user.avatarLetter);
            itemView.setOnClickListener(v -> listener.onUserClick(user));
        }
    }
}
