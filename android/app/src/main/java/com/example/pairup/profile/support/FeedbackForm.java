package com.example.pairup.profile.support;

import androidx.annotation.NonNull;
import com.example.pairup.network.ApiModels.FeedbackRequest;
import java.util.ArrayList;
import java.util.List;

/**
 * Dựng yêu cầu gửi góp ý từ những gì người dùng nhập ở màn Góp ý / Báo lỗi. Phần thuần (không dùng Android) để kiểm thử trên JVM.
 *
 * <p>Tab Góp ý gửi {@code SUGGESTION} kèm số sao; tab Báo lỗi gửi {@code BUG} kèm các khu vực lỗi đã chọn. Mỗi tab chỉ gửi trường của chính nó
 * (số sao chỉ có ở góp ý, khu vực lỗi chỉ có ở báo lỗi), trường của tab kia để null nên không gửi.</p>
 */
public final class FeedbackForm {

    /** Thứ tự khớp với năm chip của tab Báo lỗi: Đăng nhập, Ghép cặp, Âm thanh/Cuộc gọi, Gia sư AI, Thông báo. Là mã server nhận. */
    public static final String[] AREA_CODES = {"LOGIN", "MATCHING", "CALL", "AI_TUTOR", "NOTIFICATION"};

    /** Giới hạn của server (1 đến 2000 ký tự); ô nhập của app đã giới hạn 1000 nên thường không chạm tới. */
    public static final int MAX_CONTENT = 2000;

    private FeedbackForm() {
    }

    /**
     * @param bugReport    true = tab Báo lỗi
     * @param content      nội dung người dùng nhập (được cắt khoảng trắng hai đầu)
     * @param rating       số sao 1 đến 5 (chỉ dùng khi là góp ý)
     * @param selectedChips cờ chọn của năm chip, theo thứ tự {@link #AREA_CODES} (chỉ dùng khi là báo lỗi)
     * @return yêu cầu hợp lệ, hoặc null nếu nội dung rỗng (app báo "nhập nội dung trước khi gửi")
     */
    public static FeedbackRequest toRequest(boolean bugReport, @NonNull String content, int rating, @NonNull boolean[] selectedChips) {
        String text = content.trim();
        if (text.isEmpty()) {
            return null;
        }
        FeedbackRequest request = new FeedbackRequest();
        request.type = bugReport ? "BUG" : "SUGGESTION";
        request.content = text.length() > MAX_CONTENT ? text.substring(0, MAX_CONTENT) : text;
        if (bugReport) {
            List<String> areas = new ArrayList<>();
            for (int i = 0; i < AREA_CODES.length && i < selectedChips.length; i++) {
                if (selectedChips[i]) {
                    areas.add(AREA_CODES[i]);
                }
            }
            request.areas = areas.isEmpty() ? null : areas;
        } else {
            request.rating = Math.max(1, Math.min(5, rating));
        }
        return request;
    }
}
