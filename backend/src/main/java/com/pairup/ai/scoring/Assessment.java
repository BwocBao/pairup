package com.pairup.ai.scoring;

import java.util.List;

/** Phần nhận xét của AI SAU KHI server đã kiểm tra: mức phù hợp từ vựng (0..100), từ mới, điểm mạnh và một gợi ý. */
public record Assessment(double vocabAppropriateness, List<String> newWords, List<String> strengths, String suggestion) {
}
