package com.pairup.match.service;

/**
 * Nhóm bậc dùng để ghép cặp. Trình độ có 6 mức (A1, A2, B1, B2, C1, C2) nhưng ghép cặp chỉ so sánh theo 3 BẬC: A = 1, B = 2, C = 3
 * ("cùng bậc / thấp hơn / cao hơn" là so sánh giữa các bậc).
 */
public final class MatchLevels {

    private MatchLevels() {
    }

    /** A1 và A2 là 1, B1 và B2 là 2, C1 và C2 là 3. Trình độ lạ thì ném lỗi (dữ liệu hỏng, không đoán bừa). */
    public static int groupOf(String level) {
        if (level == null || level.length() != 2) {
            throw new IllegalArgumentException("Trình độ không hợp lệ: " + level);
        }
        return switch (level.charAt(0)) {
            case 'A' -> 1;
            case 'B' -> 2;
            case 'C' -> 3;
            default -> throw new IllegalArgumentException("Trình độ không hợp lệ: " + level);
        };
    }
}
