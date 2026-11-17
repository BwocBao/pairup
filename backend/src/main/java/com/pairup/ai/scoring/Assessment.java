package com.pairup.ai.scoring;

import java.util.List;

/**
 * Phần nhận xét của AI SAU KHI server đã kiểm tra ({@code feedback.v1}): điểm từ vựng (0..100, chỉ số thành phần cho công thức; {@code null} nghĩa là AI cho rằng buổi quá ít nội dung để chấm, buổi đó KHÔNG có điểm), nhận xét từ vựng, từ mới kèm nghĩa và ví dụ,
 * điểm mạnh, lỗi lặp lại và một gợi ý. Các câu nhận xét viết bằng tiếng Việt (theo lời dặn).
 */
public record Assessment(Integer vocabScore, String vocabCommentVi, List<NewWord> newWords, List<String> strengthsVi, List<RecurringError> recurringErrors, String suggestionVi) {

    /** Một từ hoặc cụm từ đáng học: từ, nghĩa tiếng Việt, câu ví dụ tiếng Anh. */
    public record NewWord(String word, String meaningVi, String example) {
    }

    /** Một lỗi lặp lại nhiều lần trong buổi: loại lỗi, ví dụ, mẹo sửa bằng tiếng Việt. */
    public record RecurringError(String type, String example, String tipVi) {
    }
}
