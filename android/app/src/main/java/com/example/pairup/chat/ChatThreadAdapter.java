package com.example.pairup.chat;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import java.util.ArrayList;
import java.util.List;

/**
 * Adapter cho đoạn chat - Figma 361:1763.
 *
 * <p>Năm loại dòng: nhãn ngày, tin nhắn nhận, tin nhắn gửi, "Đang nhập" và thẻ
 * lịch hẹn. Tin nhắn có bản dịch sẽ hiện hàng "Dịch" dưới bong bóng; chạm vào
 * hàng đó để mở/ẩn bản dịch.</p>
 */
public class ChatThreadAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private final List<ChatMessage> messages = new ArrayList<>();

    public ChatThreadAdapter(@NonNull List<ChatMessage> initialMessages) {
        messages.addAll(initialMessages);
    }

    /** Thêm tin nhắn người dùng vừa gửi (chưa nối backend). */
    public void addMessage(@NonNull ChatMessage message) {
        messages.add(message);
        notifyItemInserted(messages.size() - 1);
    }

    @Override
    public int getItemViewType(int position) {
        return messages.get(position).kind.ordinal();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        ChatMessage.Kind kind = ChatMessage.Kind.values()[viewType];
        switch (kind) {
            case DATE:
                return new DateViewHolder(inflater.inflate(R.layout.item_chat_date, parent, false));
            case TYPING:
                return new TypingViewHolder(inflater.inflate(R.layout.item_chat_typing, parent, false));
            case APPOINTMENT:
                return new AppointmentViewHolder(
                        inflater.inflate(R.layout.item_chat_appointment, parent, false));
            case INCOMING:
            case OUTGOING:
            default:
                return new MessageViewHolder(
                        inflater.inflate(R.layout.item_chat_message, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage message = messages.get(position);
        if (holder instanceof DateViewHolder) {
            ((DateViewHolder) holder).bind(message);
        } else if (holder instanceof TypingViewHolder) {
            ((TypingViewHolder) holder).bind(message);
        } else if (holder instanceof MessageViewHolder) {
            ((MessageViewHolder) holder).bind(message);
        }
        // AppointmentViewHolder: nội dung cố định theo Figma, không cần bind.
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    static class DateViewHolder extends RecyclerView.ViewHolder {

        private final TextView label;

        DateViewHolder(@NonNull View itemView) {
            super(itemView);
            label = (TextView) itemView;
        }

        void bind(@NonNull ChatMessage message) {
            label.setText(message.text);
        }
    }

    static class TypingViewHolder extends RecyclerView.ViewHolder {

        private final TextView label;

        TypingViewHolder(@NonNull View itemView) {
            super(itemView);
            label = (TextView) itemView;
        }

        void bind(@NonNull ChatMessage message) {
            label.setText(message.text);
        }
    }

    /** Bong bóng tin nhắn + hàng "Dịch" (nếu có bản dịch). */
    class MessageViewHolder extends RecyclerView.ViewHolder {

        private final TextView bubble;
        private final View translateRow;
        private final TextView translateText;

        MessageViewHolder(@NonNull View itemView) {
            super(itemView);
            bubble = itemView.findViewById(R.id.tv_message_bubble);
            translateRow = itemView.findViewById(R.id.layout_chat_translate);
            translateText = itemView.findViewById(R.id.tv_chat_translate_text);

            translateRow.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                ChatMessage message = messages.get(position);
                if (message.translation == null) {
                    return;
                }
                message.translationExpanded = !message.translationExpanded;
                notifyItemChanged(position);
            });
        }

        void bind(@NonNull ChatMessage message) {
            boolean outgoing = message.kind == ChatMessage.Kind.OUTGOING;
            bubble.setText(message.text);
            bubble.setBackgroundResource(outgoing
                    ? R.drawable.bg_chat_bubble_outgoing
                    : R.drawable.bg_chat_bubble_incoming);
            bubble.setTextColor(ContextCompat.getColor(bubble.getContext(),
                    outgoing ? R.color.white : R.color.chat_bubble_incoming_text));

            LinearLayout.LayoutParams params =
                    (LinearLayout.LayoutParams) bubble.getLayoutParams();
            params.gravity = outgoing ? Gravity.END : Gravity.START;
            bubble.setLayoutParams(params);

            if (message.translation == null) {
                translateRow.setVisibility(View.GONE);
                return;
            }
            translateRow.setVisibility(View.VISIBLE);
            translateText.setText(message.translation);
            translateText.setVisibility(
                    message.translationExpanded ? View.VISIBLE : View.GONE);
        }
    }

    static class AppointmentViewHolder extends RecyclerView.ViewHolder {

        AppointmentViewHolder(@NonNull View itemView) {
            super(itemView);
            // TODO: nối API hủy / đổi lịch hẹn khi backend sẵn sàng.
            itemView.findViewById(R.id.tv_appointment_cancel)
                    .setOnClickListener(v -> {
                    });
            itemView.findViewById(R.id.tv_appointment_change)
                    .setOnClickListener(v -> {
                    });
        }
    }
}
