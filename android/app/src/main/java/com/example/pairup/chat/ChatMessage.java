package com.example.pairup.chat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Một dòng trong màn Đoạn chat - Figma 361:1763.
 *
 * <p>Gồm nhãn ngày, tin nhắn nhận/gửi, trạng thái "Đang nhập" và thẻ lịch hẹn.
 * Tin nhắn tiếng Anh mang thêm {@link #translation}; hàng "Dịch" dưới bong bóng
 * sẽ mở/ẩn bản dịch tiếng Việt.</p>
 */
public class ChatMessage {

    public enum Kind {
        DATE,
        INCOMING,
        OUTGOING,
        TYPING,
        APPOINTMENT
    }

    @NonNull
    public final Kind kind;

    @Nullable
    public final String text;

    /** Bản dịch tiếng Việt; null nghĩa là không có nút "Dịch". */
    @Nullable
    public final String translation;

    /** true: đang mở bản dịch, false: chỉ hiện nhãn "Dịch". */
    public boolean translationExpanded;

    private ChatMessage(@NonNull Kind kind,
                        @Nullable String text,
                        @Nullable String translation,
                        boolean translationExpanded) {
        this.kind = kind;
        this.text = text;
        this.translation = translation;
        this.translationExpanded = translationExpanded;
    }

    @NonNull
    public static ChatMessage date(@NonNull String label) {
        return new ChatMessage(Kind.DATE, label, null, false);
    }

    @NonNull
    public static ChatMessage incoming(@NonNull String text,
                                       @Nullable String translation,
                                       boolean translationExpanded) {
        return new ChatMessage(Kind.INCOMING, text, translation, translationExpanded);
    }

    @NonNull
    public static ChatMessage outgoing(@NonNull String text) {
        return new ChatMessage(Kind.OUTGOING, text, null, false);
    }

    @NonNull
    public static ChatMessage typing(@NonNull String label) {
        return new ChatMessage(Kind.TYPING, label, null, false);
    }

    @NonNull
    public static ChatMessage appointment() {
        return new ChatMessage(Kind.APPOINTMENT, null, null, false);
    }
}
