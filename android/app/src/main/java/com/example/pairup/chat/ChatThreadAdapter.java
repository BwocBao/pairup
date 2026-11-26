package com.example.pairup.chat;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.GranularRoundedCorners;
import com.example.pairup.R;
import com.example.pairup.core.ui.ChatAvatar;
import java.util.List;
import java.util.Objects;

/**
 * Adapter cho đoạn chat - Figma 361:1763.
 *
 * <p>Năm loại dòng: nhãn ngày, tin nhắn nhận, tin nhắn gửi, "Đang nhập" và thẻ lịch hẹn. Tin nhắn có bản dịch sẽ hiện hàng "Dịch" dưới
 * bong bóng; chạm vào hàng đó để mở/ẩn bản dịch. Tin MÌNH gửi có thêm một dòng trạng thái nhỏ dưới bong bóng: "Đang gửi...",
 * "Gửi lỗi, chạm để gửi lại" (chạm vào tin để gửi lại) hoặc "Đã xem" (ở tin cuối mà người kia đã đọc).</p>
 *
 * <p>Danh sách được thay nguyên cả khối bằng {@link #submitList}; DiffUtil so theo {@link ChatMessage#key} nên chỉ dòng đổi mới vẽ lại.</p>
 *
 * <p>Các tin liên tiếp của cùng một người được gom thành cụm như Messenger: hai tin cùng loại (nhận/gửi) và cách nhau
 * không quá 5 phút thì nằm sát nhau (2dp), góc phía tiếp giáp bo nhỏ 6dp để trông liền khối; đổi người gửi hoặc bị ngắt
 * bởi nhãn ngày / thẻ lịch hẹn thì cách nhau 10dp và bo tròn đủ 18dp.</p>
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

    /** Người dùng chạm hàng "Dịch": mở/ẩn bản dịch, hoặc bắt đầu dịch nếu chưa có. */
    public interface OnTranslateListener {
        void onTranslate(@NonNull ChatMessage message);
    }

    /** Người dùng chạm vào ảnh của một tin để xem toàn màn hình, phóng to / thu nhỏ. */
    public interface OnImageClickListener {
        void onImageClick(@NonNull ChatMessage message);
    }

    /** Hành động trên thẻ lịch hẹn: hủy và đổi lịch của chính mình; bật hoặc tắt nhắc cho lịch của người kia. */
    public interface OnAppointmentActionListener {
        void onCancelAppointment(long atMillis);

        void onChangeAppointment(long atMillis);

        /** Máy này đã đặt nhắc cho lịch hẹn lúc {@code atMillis} chưa. */
        boolean isReminderSet(long atMillis);

        /** Bấm "Nhắc tôi" trên thẻ của người kia: đặt nhắc nếu chưa có, gỡ nếu đã có. */
        void onToggleReminder(long atMillis);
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
                    && oldItem.canTranslate == newItem.canTranslate
                    && Objects.equals(oldItem.translation, newItem.translation)
                    && oldItem.translationExpanded == newItem.translationExpanded
                    && oldItem.translationLoading == newItem.translationLoading
                    && oldItem.translationFailed == newItem.translationFailed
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

    /** Hai tin liền nhau của cùng một người, cách nhau không quá 5 phút thì coi là cùng một cụm. */
    private static final long GROUP_WINDOW_MILLIS = 5 * 60 * 1000L;
    /** Bo góc lớn của bong bóng (dp) - góc ngoài của cụm. */
    private static final float BUBBLE_RADIUS_LARGE_DP = 18f;
    /** Bo góc nhỏ (dp) ở phía tiếp giáp với tin liền kề trong cùng cụm. */
    private static final float BUBBLE_RADIUS_SMALL_DP = 6f;
    /** Khoảng cách dọc (dp) giữa hai cụm tin, và giữa hai tin trong cùng một cụm. */
    private static final int GROUP_GAP_DP = 10;
    private static final int GROUP_INNER_GAP_DP = 2;
    /** Payload rỗng đánh dấu "chỉ cần vẽ lại góc bo" - có payload nên RecyclerView không chạy hiệu ứng mờ. */
    private static final Object PAYLOAD_CORNERS = new Object();

    private final OnRetryListener retryListener;
    private final OnAppointmentActionListener appointmentListener;
    private final OnMessageActionListener messageListener;
    private final OnTranslateListener translateListener;
    private final OnImageClickListener imageListener;
    /** Avatar của người đang trò chuyện, dùng cho cột avatar cạnh tin NHẬN. */
    @Nullable
    private final String peerAvatarUrl;
    @NonNull
    private final String peerName;

    public ChatThreadAdapter(@NonNull OnRetryListener retryListener,
                             @NonNull OnAppointmentActionListener appointmentListener,
                             @NonNull OnMessageActionListener messageListener,
                             @NonNull OnTranslateListener translateListener,
                             @NonNull OnImageClickListener imageListener,
                             @Nullable String peerAvatarUrl,
                             @NonNull String peerName) {
        super(DIFF);
        this.retryListener = retryListener;
        this.appointmentListener = appointmentListener;
        this.messageListener = messageListener;
        this.translateListener = translateListener;
        this.imageListener = imageListener;
        this.peerAvatarUrl = peerAvatarUrl;
        this.peerName = peerName;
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
    public void submitList(@Nullable List<ChatMessage> list) {
        submitList(list, null);
    }

    @Override
    public void submitList(@Nullable List<ChatMessage> list, @Nullable Runnable commitCallback) {
        super.submitList(list, () -> {
            if (commitCallback != null) {
                commitCallback.run();
            }
            refreshGroupBoundary();
        });
    }

    /**
     * Góc bo của bong bóng phụ thuộc tin liền kề (xem {@link MessageViewHolder#bind}), nên sau mỗi lần danh sách đổi
     * phải vẽ lại hai dòng cuối nếu chúng là tin của cùng một người: tin mới nối vào cụm làm góc dưới của tin trước
     * nhỏ lại, còn tin cuối bị thay/bỏ thì tin trên phải bo tròn lại.
     */
    private void refreshGroupBoundary() {
        int count = getItemCount();
        if (count < 2) {
            return;
        }
        int upper = count - 2;
        int lower = count - 1;
        if (isMessageRow(upper) && isMessageRow(lower) && getItem(upper).kind == getItem(lower).kind) {
            notifyItemChanged(upper, PAYLOAD_CORNERS);
            notifyItemChanged(lower, PAYLOAD_CORNERS);
        }
    }

    /** Hai dòng liền nhau là tin của cùng một người (cùng loại) và cách nhau không quá 5 phút. */
    private boolean sameGroup(int upper, int lower) {
        if (!isMessageRow(upper) || !isMessageRow(lower)) {
            return false;
        }
        ChatMessage a = getItem(upper);
        ChatMessage b = getItem(lower);
        if (a.kind != b.kind) {
            return false;
        }
        if (a.createdAtMillis <= 0 || b.createdAtMillis <= 0) {
            return true;        // thiếu mốc giờ thì chỉ dựa vào người gửi
        }
        return b.createdAtMillis - a.createdAtMillis <= GROUP_WINDOW_MILLIS;
    }

    private boolean isMessageRow(int position) {
        if (position < 0 || position >= getItemCount()) {
            return false;
        }
        ChatMessage.Kind kind = getItem(position).kind;
        return kind == ChatMessage.Kind.INCOMING || kind == ChatMessage.Kind.OUTGOING;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage message = getItem(position);
        if (holder instanceof DateViewHolder) {
            ((DateViewHolder) holder).bind(message);
        } else if (holder instanceof TypingViewHolder) {
            ((TypingViewHolder) holder).bind(message);
        } else if (holder instanceof MessageViewHolder) {
            ((MessageViewHolder) holder).bind(message, position);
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
        private final TextView translateLabel;
        private final TextView translateText;
        private final View avatarContainer;
        private final ImageView avatarPhoto;
        private final TextView avatarLetter;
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
            translateLabel = itemView.findViewById(R.id.tv_chat_translate_label);
            translateText = itemView.findViewById(R.id.tv_chat_translate_text);
            avatarContainer = itemView.findViewById(R.id.layout_message_avatar);
            avatarPhoto = itemView.findViewById(R.id.iv_chat_avatar);
            avatarLetter = itemView.findViewById(R.id.tv_chat_avatar_letter);

            translateRow.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                ChatMessage message = getItem(position);
                if (!message.canTranslate || message.translationLoading) {
                    return;
                }
                translateListener.onTranslate(message);
            });

            // Tin gửi lỗi: chạm vào cả tin để gửi lại. Tin ảnh: chạm để xem toàn màn hình.
            itemView.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                ChatMessage message = getItem(position);
                if (message.status == ChatMessage.Status.FAILED && message.clientMsgId != null) {
                    retryListener.onRetry(message.clientMsgId);
                    return;
                }
                if (message.isImage && !message.deleted) {
                    imageListener.onImageClick(message);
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

        void bind(@NonNull ChatMessage message, int position) {
            boolean outgoing = message.kind == ChatMessage.Kind.OUTGOING;
            boolean firstInGroup = !sameGroup(position - 1, position);
            boolean lastInGroup = !sameGroup(position, position + 1);
            applyGroupSpacing(firstInGroup);
            bindAvatar(outgoing, lastInGroup);

            boolean showImage = message.isImage && !message.deleted;
            LinearLayout.LayoutParams imageParams = (LinearLayout.LayoutParams) image.getLayoutParams();
            imageParams.gravity = outgoing ? Gravity.END : Gravity.START;
            image.setLayoutParams(imageParams);

            if (showImage) {
                bubble.setVisibility(View.GONE);
                image.setVisibility(View.VISIBLE);
                bindImage(message, outgoing, firstInGroup, lastInGroup);
            } else {
                image.setVisibility(View.GONE);
                Glide.with(image).clear(image);      // dòng được tái sử dụng: bỏ ảnh của tin trước
                bubble.setVisibility(View.VISIBLE);
                bindBubble(message, outgoing, firstInGroup, lastInGroup);
            }

            boolean showEdited = message.edited && !message.deleted;
            editedText.setVisibility(showEdited ? View.VISIBLE : View.GONE);
            if (showEdited) {
                LinearLayout.LayoutParams editedParams = (LinearLayout.LayoutParams) editedText.getLayoutParams();
                editedParams.gravity = outgoing ? Gravity.END : Gravity.START;
                editedText.setLayoutParams(editedParams);
            }

            bindStatus(message, outgoing);
            bindTranslation(message, outgoing);
        }

        /**
         * Hàng "Dịch" dưới bong bóng: chỉ có ở tin chữ không phải tiếng Việt. Đang dịch thì nhãn đổi thành "Đang dịch…",
         * lỗi thì "Không dịch được, chạm để thử lại"; dịch xong thì mở/ẩn bản dịch theo trạng thái.
         */
        private void bindTranslation(@NonNull ChatMessage message, boolean outgoing) {
            if (!message.canTranslate) {
                translateRow.setVisibility(View.GONE);
                return;
            }
            translateRow.setVisibility(View.VISIBLE);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) translateRow.getLayoutParams();
            params.gravity = outgoing ? Gravity.END : Gravity.START;
            translateRow.setLayoutParams(params);

            if (message.translationLoading) {
                translateLabel.setText(R.string.chat_translate_loading);
                translateText.setVisibility(View.GONE);
                return;
            }
            if (message.translationFailed) {
                translateLabel.setText(R.string.chat_translate_failed);
                translateText.setVisibility(View.GONE);
                return;
            }
            translateLabel.setText(R.string.chat_thread_translate);
            if (message.translation == null) {
                translateText.setVisibility(View.GONE);
                return;
            }
            translateText.setText(message.translation);
            translateText.setVisibility(message.translationExpanded ? View.VISIBLE : View.GONE);
        }

        /** Tin đầu cụm cách cụm trước 10dp; các tin sau trong cùng cụm chỉ cách 2dp cho liền khối. */
        private void applyGroupSpacing(boolean firstInGroup) {
            if (!(itemView.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
                return;
            }
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) itemView.getLayoutParams();
            int top = Math.round((firstInGroup ? GROUP_GAP_DP : GROUP_INNER_GAP_DP)
                    * itemView.getResources().getDisplayMetrics().density);
            if (params.topMargin != top) {
                params.topMargin = top;
                itemView.setLayoutParams(params);
            }
        }

        /**
         * Cột avatar bên trái chỉ dành cho tin NHẬN và luôn được giữ chỗ, nên các bong bóng trong cùng cụm thẳng lề;
         * avatar chỉ vẽ ở tin cuối cụm giống Messenger. Tin của MÌNH không có avatar nên cột này ẩn hẳn.
         */
        private void bindAvatar(boolean outgoing, boolean lastInGroup) {
            avatarContainer.setVisibility(outgoing ? View.GONE : View.VISIBLE);
            if (outgoing) {
                return;
            }
            if (lastInGroup) {
                ChatAvatar.bind(itemView, peerAvatarUrl, peerName);
                return;
            }
            Glide.with(avatarPhoto).clear(avatarPhoto);
            avatarPhoto.setVisibility(View.GONE);
            avatarLetter.setVisibility(View.GONE);
        }

        /**
         * Bán kính bốn góc theo thứ tự trên-trái, trên-phải, dưới-phải, dưới-trái. Góc ngoài của cụm bo 18dp;
         * góc ở phía tiếp giáp với tin liền kề (trái với tin nhận, phải với tin gửi) chỉ bo 6dp để hai bong bóng
         * trông liền khối.
         */
        private float[] cornerRadii(boolean outgoing, boolean firstInGroup, boolean lastInGroup) {
            float density = itemView.getResources().getDisplayMetrics().density;
            float large = BUBBLE_RADIUS_LARGE_DP * density;
            float small = BUBBLE_RADIUS_SMALL_DP * density;
            float top = firstInGroup ? large : small;
            float bottom = lastInGroup ? large : small;
            return outgoing
                    ? new float[]{large, top, bottom, large}
                    : new float[]{top, large, large, bottom};
        }

        /** Bong bóng chữ, hoặc câu "Tin nhắn đã được thu hồi" (nghiêng, mờ, màu trung tính cho cả hai bên) khi tin đã bị thu hồi. */
        private void bindBubble(@NonNull ChatMessage message, boolean outgoing, boolean firstInGroup, boolean lastInGroup) {
            boolean deleted = message.deleted;
            // Chữ nghiêng giả lập chìa nét cuối sang phải, mà TextView chỉ vẽ trong vùng nội dung (kể cả thêm lề cũng bị cắt): nét "i" của "thu hồi" bị mất
            // (đã thấy trên emulator). Thêm một dấu cách cuối câu để chừa chỗ ngay trong nội dung.
            bubble.setText(deleted ? bubble.getContext().getString(R.string.chat_message_deleted) + " " : message.text);
            // tin đã thu hồi dùng nền và màu chữ của tin nhận cho cả hai bên: bong bóng cam với chữ xám sẽ khó đọc
            boolean orange = outgoing && !deleted;
            float[] radii = cornerRadii(outgoing, firstInGroup, lastInGroup);
            GradientDrawable background = new GradientDrawable();
            background.setShape(GradientDrawable.RECTANGLE);
            background.setColor(ContextCompat.getColor(bubble.getContext(),
                    orange ? R.color.chat_bubble_outgoing : R.color.chat_bubble_incoming));
            // setCornerRadii cần 8 giá trị: mỗi góc một cặp (bán kính ngang, dọc)
            background.setCornerRadii(new float[]{
                    radii[0], radii[0], radii[1], radii[1],
                    radii[2], radii[2], radii[3], radii[3]});
            bubble.setBackground(background);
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

        /** Ảnh của tin ảnh: ảnh trên server nếu đã có, không thì ảnh vừa chọn trên máy (lúc đang tải lên). Bo góc theo cụm, cắt vừa khung. */
        private void bindImage(@NonNull ChatMessage message, boolean outgoing, boolean firstInGroup, boolean lastInGroup) {
            Object source = message.imageUrl != null ? message.imageUrl
                    : message.localImage != null ? Uri.parse(message.localImage) : null;
            image.setAlpha(message.status == ChatMessage.Status.SENDING ? 0.6f : 1f);   // mờ đi trong lúc đang tải lên
            if (source == null) {
                Glide.with(image).clear(image);
                return;
            }
            float[] radii = cornerRadii(outgoing, firstInGroup, lastInGroup);
            Glide.with(image).load(source)
                    .transform(new CenterCrop(), new GranularRoundedCorners(radii[0], radii[1], radii[2], radii[3]))
                    .into(image);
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
        private final TextView remind;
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
            remind = itemView.findViewById(R.id.tv_appointment_remind);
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

            // Thẻ do người kia gửi: nút "Nhắc tôi" để máy này cũng đổ chuông trước giờ hẹn (thẻ của mình đã có chuông từ lúc đặt lịch).
            boolean remindable = ChatAppointment.canRemind(message.mine, message.appointmentCancelled, atMillis, System.currentTimeMillis());
            remind.setVisibility(remindable ? View.VISIBLE : View.GONE);
            if (remindable) {
                showReminderState(listener.isReminderSet(atMillis));
                remind.setOnClickListener(v -> {
                    listener.onToggleReminder(atMillis);
                    showReminderState(listener.isReminderSet(atMillis));
                });
            }
        }

        private void showReminderState(boolean set) {
            remind.setText(set ? R.string.chat_appointment_reminder_on : R.string.chat_appointment_remind);
        }
    }
}
