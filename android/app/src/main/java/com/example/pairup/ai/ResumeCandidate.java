package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiSession;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Chọn buổi để hiện ở "Tiếp tục buổi trước" (hàm thuần, có test {@code ResumeCandidateTest}).
 *
 * <p>Là buổi MỚI NHẤT có ít nhất một lượt nói. Nếu buổi đó đã được tiếp tục bằng một buổi khác (server báo 409 ALREADY_RESUMED) thì không có gì để tiếp tục
 * (null): người học đã tiếp tục rồi, hoặc buổi nối tiếp chưa có lượt nào. Danh sách phải mới nhất trước, đúng thứ tự server trả.</p>
 */
public final class ResumeCandidate {

    private ResumeCandidate() {
    }

    @Nullable
    public static AiSession pick(@Nullable List<AiSession> newestFirst) {
        if (newestFirst == null) {
            return null;
        }
        Set<String> resumed = new HashSet<>();
        for (AiSession session : newestFirst) {
            if (session != null && session.resumedFromId != null) {
                resumed.add(session.resumedFromId);
            }
        }
        for (AiSession session : newestFirst) {
            if (session == null || session.id == null || session.turnCount < 1) {
                continue;
            }
            return resumed.contains(session.id) ? null : session;
        }
        return null;
    }

    /** Có đang chạy dở không (phải kết thúc trước khi tiếp tục hoặc bắt đầu buổi mới). */
    public static boolean isActive(@NonNull AiSession session) {
        return "ACTIVE".equals(session.status);
    }
}
