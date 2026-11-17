package com.pairup.ai.llm;

/** Một dòng của bản ghi hội thoại gửi để nhận xét cuối buổi: lời người học (LEARNER, đã qua PromptGuard) hoặc lời gia sư (PARTNER). */
public record TranscriptLine(boolean learner, String text) {
}
