package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * "Kỹ năng trung bình" ở màn Hồ sơ: điểm thành phần trung bình của các buổi luyện với gia sư AI có điểm GẦN ĐÂY NHẤT (mặc định 10 buổi, cấu hình
 * {@code pairup.progress.average-skill-sessions}). Khác {@code skills} ở màn Tiến bộ (so hai tuần): đây là một bức tranh chung, không phụ thuộc tuần.
 * Mỗi điểm là số nguyên 0 đến 100 (trung bình rồi làm tròn); kỹ năng không có mẫu nào (ví dụ phát âm khi app chưa từng gửi độ tin cậy) là null.
 */
public record AverageSkillsResponse(
        @Schema(description = "Ngữ pháp.", nullable = true, example = "62")
        Integer grammar,
        @Schema(description = "Từ vựng.", nullable = true, example = "70")
        Integer vocabulary,
        @Schema(description = "Lưu loát (tốc độ nói và độ dài câu).", nullable = true, example = "75")
        Integer fluency,
        @Schema(description = "Phát âm: chỉ là ƯỚC LƯỢNG từ độ tin cậy nhận dạng giọng nói; null khi app không gửi độ tin cậy.", nullable = true, example = "78")
        Integer pronunciation,
        @Schema(description = "Số buổi được dùng để tính (tối đa bằng cấu hình, 0 khi chưa có buổi AI nào có điểm).", example = "6")
        int sessions) {
}
