package com.example.pairup.chat;

import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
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

    /** Giữ lâu một tin của MÌNH (đã có mã trên server) để mở bảng Sửa / Thu hồi. Tin của người kia và tin chưa có mã không gọi. */
    public interface OnMessageActionListener {
        void onMessageLongPress(@NonNull ChatMessage message);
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
                    && oldItem.appointmentCancelled == newItem.appointmentCancelled
                    && oldItem.serverId == newItem.serverId
                    && oldItem.isImage == newItem.isImage
                    && Objects.equals(oldItem.imageUrl, newItem.imageUrl)
                    && Objects.equals(oldItem.localImage, newItem.localImage)
                    && oldItem.edited == newItem.edited
                    && oldItem.deleted == newItem.deleted;
        }
    };

    private final OnRetryListener retryListener;
    private final OnAppointmentActionListener appointmentListener;
    private final OnMessageActionListener messageListener;

    public ChatThreadAdapter(@NonNull OnRetryListener retryListener,
                             @NonNull OnAppointmentActionListener appointmentListener,
                             @NonNull OnMessageActionListener messageListener) {
        super(DIFF);
        this.retryListener = retryListener;
        this.appointmentListener = appointmentListener;
        this.messageListener = messageListener;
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

    /**
     * Bong bóng tin nhắn (hoặc ảnh) + nhãn "đã chỉnh sửa" + hàng "Dịch" (nếu có bản dịch) + dòng trạng thái (tin mình gửi).
     * Tin ảnh hiện ảnh thay cho bong bóng; tin đã thu hồi hiện câu "Tin nhắn đã được thu hồi" (chữ nghiêng, mờ) ở đúng chỗ đó.
     */
    class MessageViewHolder extends RecyclerView.ViewHolder {
        private final TextView bubble;
        private final ImageView image;
        private final TextView editedText;
        private final TextView statusText;
        private final View translateRow;
        private final TextView translateText;
        /** Kiểu chữ gốc của bong bóng (Inter thường), để trả lại sau khi một dòng được dùng tạm cho tin đã thu hồi (chữ nghiêng). */
        private final Typeface normalTypeface;

        MessageViewHolder(@NonNull View itemView) {
            super(itemView);
            bubble = itemView.findViewById(R.id.tv_message_bubble);
            image = itemView.findViewById(R.id.iv_message_image);
            editedText = itemView.findViewById(R.id.tv_message_edited);
            normalTypeface = bubble.getTypeface();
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

            // Giữ lâu tin của MÌNH (đã có mã trên server, chưa thu hồi) để Sửa / Thu hồi. Tin của người kia thì không có gì để làm.
            itemView.setOnLongClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return false;
                }
                ChatMessage message = getItem(position);
                if (!MessageRules.canDelete(message.mine, message.deleted, message.serverId)) {
                    return false;
                }
                messageListener.onMessageLongPress(message);
                return true;
            });
        }

        void bind(@NonNull ChatMessage message) {
            boolean outgoing = message.kind == ChatMessage.Kind.OUTGOING;
            boolean showImage = message.isImage && !message.deleted;
            LinearLayout.LayoutParams imageParams = (LinearLayout.LayoutParams) image.getLayoutParams();
            imageParams.gravity = outgoing ? Gravity.END : Gravity.START;
            image.setLayoutParams(imageParams);

            if (showImage) {
                bubble.setVisibility(View.GONE);
                image.setVisibility(View.VISIBLE);
                bindImage(message);
            } else {
                image.setVisibility(View.GONE);
                Glide.with(image).clear(image);      // dòng được tái sử dụng: bỏ ảnh của tin trước
                bubble.setVisibility(View.VISIBLE);
                bindBubble(message, outgoing);
            }

            boolean showEdited = message.edited && !message.deleted;
            editedText.setVisibility(showEdited ? View.VISIBLE : View.GONE);
            if (showEdited) {
                LinearLayout.LayoutParams editedParams = (LinearLayout.LayoutParams) editedText.getLayoutParams();
                editedParams.gravity = outgoing ? Gravity.END : Gravity.START;
                editedText.setLayoutParams(editedParams);
            }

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

        /** Bong bóng chữ, hoặc câu "Tin nhắn đã được thu hồi" (nghiêng, mờ, màu trung tính cho cả hai bên) khi tin đã bị thu hồi. */
        private void bindBubble(@NonNull ChatMessage message, boolean outgoing) {
            boolean deleted = message.deleted;
            // Chữ nghiêng giả lập chìa nét cuối sang phải, mà TextView chỉ vẽ trong vùng nội dung (kể cả thêm lề cũng bị cắt): nét "i" của "thu hồi" bị mất
            // (đã thấy trên emulator). Thêm một dấu cách cuối câu để chừa chỗ ngay trong nội dung.
            bubble.setText(deleted ? bubble.getContext().getString(R.string.chat_message_deleted) + " " : message.text);
            // tin đã thu hồi dùng nền và màu chữ của tin nhận cho cả hai bên: bong bóng cam với chữ xám sẽ khó đọc
            boolean orange = outgoing && !deleted;
            bubble.setBackgroundResource(orange
                    ? R.drawable.bg_chat_bubble_outgoing
                    : R.drawable.bg_chat_bubble_incoming);
            bubble.setTextColor(ContextCompat.getColor(bubble.getContext(),
                    orange ? R.color.white : R.color.chat_bubble_incoming_text));
            bubble.setAlpha(deleted ? 0.65f : 1f);
            if (deleted) {
                bubble.setTypeface(normalTypeface, Typeface.ITALIC);
            } else {
                bubble.setTypeface(normalTypeface);
            }
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) bubble.getLayoutParams();
            params.gravity = outgoing ? Gravity.END : Gravity.START;
            bubble.setLayoutParams(params);
        }

        /** Ảnh của tin ảnh: ảnh trên server nếu đã có, không thì ảnh vừa chọn trên máy (lúc đang tải lên). Bo góc, cắt vừa khung. */
        private void bindImage(@NonNull ChatMessage message) {
            Object source = message.imageUrl != null ? message.imageUrl
                    : message.localImage != null ? Uri.parse(message.localImage) : null;
            image.setAlpha(message.status == ChatMessage.Status.SENDING ? 0.6f : 1f);   // mờ đi trong lúc đang tải lên
            if (source == null) {
                Glide.with(image).clear(image);
                return;
            }
            int radius = Math.round(15 * image.getResources().getDisplayMetrics().density);
            Glide.with(image).load(source).transform(new CenterCrop(), new RoundedCorners(radius)).into(image);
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
