package com.pairup.ai.llm;

/**
 * Một lượt trong lịch sử hội thoại gửi kèm cho mô hình: lời người học ({@code learner = true}, đã qua PromptGuard) hoặc lời gia sư đã đáp.
 * {@code wrap} = true thì lời người học được bọc trong thẻ dữ liệu {@code <learner_speech>}; false chỉ dùng cho lời nhắn giả mở đầu của hệ thống.
 */
public record ChatMessage(boolean learner, String text, boolean wrap) {

    /** Lời người học (bọc thẻ dữ liệu) hoặc lời gia sư. */
    public ChatMessage(boolean learner, String text) {
        this(learner, text, true);
    }
}
