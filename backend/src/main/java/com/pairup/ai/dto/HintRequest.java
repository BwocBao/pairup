package com.pairup.ai.dto;

import java.util.UUID;

/** Nội dung khung {@code /app/ai/hint}: xin gợi ý "tôi nên nói gì" cho buổi luyện đang chạy. */
public record HintRequest(UUID sessionId) {
}
