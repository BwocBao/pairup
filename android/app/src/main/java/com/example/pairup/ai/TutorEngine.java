package com.example.pairup.ai;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Cổng giao tiếp với "bộ não" gia sư AI.
 *
 * <p>Hiện tại dùng {@link FakeTutorEngine} chạy offline. Khi có backend, chỉ cần viết một
 * {@code RemoteTutorEngine} gọi {@code POST /api/ai/practice/turn} với
 * {@code {topicId, level, history, transcript}} và trả về đúng {@link TutorReply}; màn hình
 * không phải sửa gì.</p>
 */
public interface TutorEngine {

    /**
     * Chấm câu người học vừa nói và chọn câu AI nói tiếp.
     *
     * @param topic      chủ đề đang luyện
     * @param history    các lượt trước đó (AI và người học), cũ nhất trước
     * @param transcript câu người học vừa nói (đã nhận dạng giọng nói)
     */
    @NonNull
    TutorReply reply(@NonNull PracticeTopic topic,
                     @NonNull List<TutorTurn> history,
                     @NonNull String transcript);
}
