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

    /** Hai hành động trên thẻ lịch hẹn của chính mình. */
    public interface OnAppointmentActionListener {
        void onCancelAppointment(long atMillis);

        void onChangeAppointment(long atMillis);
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
                    && oldItem.translationExpanded == newItem.translationExpanded
                    && oldItem.mine == newItem.mine
                    && oldItem.appointmentAtMillis == newItem.appointmentAtMillis
                    && oldItem.appointmentCancelled == newItem.appointmentCancelled;
        }
    };

    private final OnRetryListener retryListener;
    private final OnAppointmentActionListener appointmentListener;

    public ChatThreadAdapter(@NonNull OnRetryListener retryListener,
                             @NonNull OnAppointmentActionListener appointmentListener) {
        super(DIFF);
        this.retryListener = retryListener;
        this.appointmentListener = appointmentListener;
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
                        inflater.inflate(R.layout.item_chat_appointment, parent, false),
                        appointmentListener);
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
        } else if (holder instanceof AppointmentViewHolder) {
            ((AppointmentViewHolder) holder).bind(message);
        }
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

    /** Thẻ lịch hẹn - Figma 365:1624. Nội dung ngày/giờ lấy từ tin đã mã hóa. */
    static class AppointmentViewHolder extends RecyclerView.ViewHolder {
        private final TextView day;
        private final TextView date;
        private final TextView month;
        private final TextView time;
        private final TextView footer;
        private final View cancel;
        private final View change;
        private final OnAppointmentActionListener listener;

        AppointmentViewHolder(@NonNull View itemView, @NonNull OnAppointmentActionListener listener) {
            super(itemView);
            this.listener = listener;
            day = itemView.findViewById(R.id.tv_appointment_day);
            date = itemView.findViewById(R.id.tv_appointment_date);
            month = itemView.findViewById(R.id.tv_appointment_month);
            time = itemView.findViewById(R.id.tv_appointment_time);
            footer = itemView.findViewById(R.id.tv_appointment_booked);
            cancel = itemView.findViewById(R.id.tv_appointment_cancel);
            change = itemView.findViewById(R.id.tv_appointment_change);
        }

        void bind(@NonNull ChatMessage message) {
            long atMillis = message.appointmentAtMillis;
            day.setText(ChatAppointment.weekday(itemView.getContext(), atMillis));
            date.setText(ChatAppointment.dayOfMonth(atMillis));
            month.setText(ChatAppointment.month(itemView.getContext(), atMillis));
            time.setText(ChatAppointment.time(itemView.getContext(), atMillis));

            boolean manageable = message.mine && !message.appointmentCancelled;
            if (message.appointmentCancelled) {
                footer.setText(R.string.chat_appointment_cancelled);
            } else if (message.mine) {
                footer.setText(R.string.chat_appointment_booked);
            } else {
                footer.setText(R.string.chat_appointment_peer_booked);
            }
            cancel.setVisibility(manageable ? View.VISIBLE : View.GONE);
            change.setVisibility(manageable ? View.VISIBLE : View.GONE);

            cancel.setOnClickListener(v -> {
                if (manageable) {
                    listener.onCancelAppointment(atMillis);
                }
            });
            change.setOnClickListener(v -> {
                if (manageable) {
                    listener.onChangeAppointment(atMillis);
                }
            });
        }
    }
}
