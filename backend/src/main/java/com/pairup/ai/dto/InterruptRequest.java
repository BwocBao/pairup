package com.pairup.ai.dto;

import java.util.UUID;

/** Nội dung khung {@code /app/ai/interrupt}: người học bấm "Ngắt" trong buổi luyện đang chạy. */
public record InterruptRequest(UUID sessionId) {
}
