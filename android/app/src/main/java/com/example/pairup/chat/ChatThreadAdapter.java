package com.example.pairup.chat;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import java.util.Objects;

/**
 * Adapter cho đoạn chat - Figma 361:1763.
 *
 * <p>Năm loại dòng: nhãn ngày, tin nhắn nhận, tin nhắn gửi, "Đang nhập" và thẻ lịch hẹn. Tin nhắn có bản dịch sẽ hiện hàng "Dịch" dưới
 * bong bóng; chạm vào hàng đó để mở/ẩn bản dịch. Tin MÌNH gửi có thêm một dòng trạng thái nhỏ dưới bong bóng: "Đang gửi...",
 * "Gửi lỗi, chạm để gửi lại" (chạm vào tin để gửi lại) hoặc "Đã xem" (ở tin cuối mà người kia đã đọc).</p>
 *
 * <p>Danh sách được thay nguyên cả khối bằng {@link #submitList}; DiffUtil so theo {@link ChatMessage#key} nên chỉ dòng đổi mới vẽ lại.</p>
 */
public class ChatThreadAdapter extends ListAdapter<ChatMessage, RecyclerView.ViewHolder> {

    /** Người dùng chạm vào một tin gửi lỗi để gửi lại. */
    public interface OnRetryListener {
        void onRetry(@NonNull String clientMsgId);
    }

    private static final DiffUtil.ItemCallback<ChatMessage> DIFF = new DiffUtil.ItemCallback<ChatMessage>() {
        @Override
        public boolean areItemsTheSame(@NonNull ChatMessage oldItem, @NonNull ChatMessage newItem) {
            return oldItem.kind == newItem.kind && oldItem.key != null && oldItem.key.equals(newItem.key);
        }

        @Override
        public boolean areContentsTheSame(@NonNull ChatMessage oldItem, @NonNull ChatMessage newItem) {
            return Objects.equals(oldItem.text, newItem.text)
                    && Objects.equals(oldItem.status, newItem.status)
                    && oldItem.translationExpanded == newItem.translationExpanded;
        }
    };

    private final OnRetryListener retryListener;

    public ChatThreadAdapter(@NonNull OnRetryListener retryListener) {
        super(DIFF);
        this.retryListener = retryListener;
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).kind.ordinal();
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
        ChatMessage message = getItem(position);
        if (holder instanceof DateViewHolder) {
            ((DateViewHolder) holder).bind(message);
        } else if (holder instanceof TypingViewHolder) {
            ((TypingViewHolder) holder).bind(message);
        } else if (holder instanceof MessageViewHolder) {
            ((MessageViewHolder) holder).bind(message);
        }
        // AppointmentViewHolder: nội dung cố định theo Figma, không cần bind.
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

    /** Bong bóng tin nhắn + hàng "Dịch" (nếu có bản dịch) + dòng trạng thái (tin mình gửi). */
    class MessageViewHolder extends RecyclerView.ViewHolder {
        private final TextView bubble;
        private final TextView statusText;
        private final View translateRow;
        private final TextView translateText;

        MessageViewHolder(@NonNull View itemView) {
            super(itemView);
            bubble = itemView.findViewById(R.id.tv_message_bubble);
            statusText = itemView.findViewById(R.id.tv_message_status);
            translateRow = itemView.findViewById(R.id.layout_chat_translate);
            translateText = itemView.findViewById(R.id.tv_chat_translate_text);

            translateRow.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                ChatMessage message = getItem(position);
                if (message.translation == null) {
                    return;
                }
                message.translationExpanded = !message.translationExpanded;
                notifyItemChanged(position);
            });

            // Tin gửi lỗi: chạm vào cả tin để gửi lại
            itemView.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                ChatMessage message = getItem(position);
                if (message.status == ChatMessage.Status.FAILED && message.clientMsgId != null) {
                    retryListener.onRetry(message.clientMsgId);
                }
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

            bindStatus(message, outgoing);

            if (message.translation == null) {
                translateRow.setVisibility(View.GONE);
                return;
            }
            translateRow.setVisibility(View.VISIBLE);
            translateText.setText(message.translation);
            translateText.setVisibility(
                    message.translationExpanded ? View.VISIBLE : View.GONE);
        }

        private void bindStatus(@NonNull ChatMessage message, boolean outgoing) {
            int label = 0;
            if (outgoing) {
                switch (message.status) {
                    case SENDING:
                        label = R.string.chat_status_sending;
                        break;
                    case FAILED:
                        label = R.string.chat_status_failed;
                        break;
                    case SEEN:
                        label = R.string.chat_status_seen;
                        break;
                    default:
                        break;
                }
            }
            if (label == 0) {
                statusText.setVisibility(View.GONE);
                return;
            }
            statusText.setText(label);
            statusText.setTextColor(ContextCompat.getColor(statusText.getContext(),
                    message.status == ChatMessage.Status.FAILED ? R.color.chat_status_failed : R.color.chat_translate_label));
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) statusText.getLayoutParams();
            params.gravity = Gravity.END;
            statusText.setLayoutParams(params);
            statusText.setVisibility(View.VISIBLE);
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
