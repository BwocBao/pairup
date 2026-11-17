package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Bản nhận xét cuối buổi luyện với AI. {@code status} cho biết app nên hiện gì: PENDING (đang chấm, hỏi lại sau vài giây), OK (có điểm),
 * INSUFFICIENT (chưa đủ dữ liệu để chấm), FAILED (chưa chấm được). Mọi điểm là null trừ khi status = OK.
 */
public record AiFeedbackResponse(
        @Schema(description = "`PENDING` đang chấm (hỏi lại sau vài giây); `OK` có điểm; `INSUFFICIENT` chưa đủ dữ liệu để chấm (cần tối thiểu 3 lượt nói và 40 từ hoặc 60 giây nói, hoặc AI cho rằng buổi quá ít nội dung để chấm từ vựng; khi đó vẫn có nhận xét chữ như `suggestion`); `FAILED` chưa chấm được.",
                allowableValues = {"PENDING", "OK", "INSUFFICIENT", "FAILED"}, example = "OK")
        String status,
        @Schema(description = "Điểm tổng 0-100. null khi status khác OK.", nullable = true, example = "74")
        Integer scoreTotal,
        @Schema(description = "Điểm ngữ pháp 0-100 (trọng số 35%). null khi không đủ dữ liệu.", nullable = true, example = "80")
        Integer scoreGrammar,
        @Schema(description = "Điểm từ vựng 0-100 (trọng số 25%).", nullable = true, example = "70")
        Integer scoreVocab,
        @Schema(description = "Điểm lưu loát 0-100 (trọng số 25%): tốc độ nói và độ dài câu.", nullable = true, example = "72")
        Integer scoreFluency,
        @Schema(description = "Điểm phát âm 0-100 (trọng số 15%), chỉ là ƯỚC LƯỢNG từ độ tin cậy của nhận dạng giọng nói; app nên ghi rõ \"ước lượng\". null khi app không gửi độ tin cậy.",
                nullable = true, example = "85")
        Integer scorePronunciation,
        @Schema(description = "Xếp loại theo điểm tổng: `Xuất sắc` (từ 90), `Rất tốt` (80-89), `Tốt` (65-79), `Khá` (50-64), `Cần cố gắng` (dưới 50). null khi không có điểm.",
                nullable = true, example = "Tốt")
        String label,
        @Schema(description = "Tốc độ nói, từ trên phút. null khi app không báo thời gian nói.", nullable = true, example = "92.5")
        Double wpm,
        @Schema(description = "Tổng số từ người học đã nói. null khi chưa có nhận xét.", nullable = true, example = "96")
        Integer wordCount,
        @Schema(description = "Số lỗi ngữ pháp chắc chắn (đã loại lỗi nhận nhầm và câu máy nghe chưa rõ). null khi không có điểm.", nullable = true, example = "3")
        Integer errorCount,
        @Schema(description = "Các lỗi cần sửa (tối đa 30): câu gốc, câu đã sửa, giải thích bằng tiếng Việt. Rỗng khi không có.")
        List<Error> errors,
        @Schema(description = "Nhận xét ngắn (tiếng Việt) về cách dùng từ vựng của người học trong buổi. null khi không có.", nullable = true)
        String vocabCommentVi,
        @Schema(description = "Từ và cụm từ mới đáng học (tối đa 5), mỗi mục có nghĩa tiếng Việt và câu ví dụ. Rỗng khi không có.")
        List<NewWord> newWords,
        @Schema(description = "Điểm mạnh của người học (tối đa 5 câu tiếng Việt, thường 1 đến 2). Rỗng khi không có.")
        List<String> strengths,
        @Schema(description = "Lỗi lặp lại nhiều lần trong buổi (tối đa 3): loại lỗi, ví dụ, mẹo sửa. Rỗng khi không có.")
        List<RecurringError> recurringErrors,
        @Schema(description = "Gợi ý luyện tập tiếp theo (tiếng Việt). null khi không có.", nullable = true)
        String suggestion,
        @Schema(description = "Điểm tổng của buổi gần nhất TRƯỚC buổi này (chỉ tính buổi có điểm và chưa xóa). null nếu chưa có.", nullable = true, example = "70")
        Integer previousScore,
        @Schema(description = "Chênh lệch so với buổi trước (điểm tổng hiện tại trừ `previousScore`), để hiện \"+4 so với buổi trước\". null nếu không so sánh được.",
                nullable = true, example = "4")
        Integer deltaVsPrevious,
        @Schema(description = "Có khi chính buổi này làm người dùng được TỰ NÂNG trình độ: app hiện popup chúc mừng \"B1 → B2\". null nếu không nâng.", nullable = true)
        LevelUp levelUp) {

    /** Trình độ trước và sau khi tự nâng. */
    public record LevelUp(
            @Schema(description = "Trình độ trước khi nâng.", example = "B1")
            String fromLevel,
            @Schema(description = "Trình độ mới.", example = "B2")
            String toLevel) {
    }

    /** Một từ hoặc cụm từ đáng học. */
    public record NewWord(
            @Schema(description = "Từ hoặc cụm từ tiếng Anh.", example = "reservation")
            String word,
            @Schema(description = "Nghĩa tiếng Việt. Rỗng nếu AI không cho.", example = "đặt chỗ trước")
            String meaningVi,
            @Schema(description = "Câu ví dụ tiếng Anh. Rỗng nếu AI không cho.", example = "I have a reservation for two.")
            String example) {
    }

    /** Một lỗi lặp lại nhiều lần trong buổi. */
    public record RecurringError(
            @Schema(description = "Loại lỗi (ví dụ article, tense).", example = "article")
            String type,
            @Schema(description = "Ví dụ lấy từ buổi luyện.", example = "I have reservation")
            String example,
            @Schema(description = "Mẹo sửa bằng tiếng Việt.", example = "Nhớ thêm a trước danh từ đếm được số ít.")
            String tipVi) {
    }

    /** Một lỗi cần sửa. */
    public record Error(
            @Schema(description = "Câu người học đã nói.", example = "I goes to school yesterday")
            String original,
            @Schema(description = "Câu đã sửa.", nullable = true, example = "I went to school yesterday")
            String corrected,
            @Schema(description = "Giải thích lỗi bằng tiếng Việt.", nullable = true, example = "Quá khứ của go là went")
            String explanationVi) {
    }

    /** Chưa có nhận xét (worker đang chấm). */
    public static AiFeedbackResponse pending() {
        return new AiFeedbackResponse("PENDING", null, null, null, null, null, null, null, null, null, List.of(), null, List.of(), List.of(), List.of(), null, null, null, null);
    }
}
