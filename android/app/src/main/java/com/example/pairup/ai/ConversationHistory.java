package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiTurn;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToLongFunction;

/**
 * Phần hội thoại ĐÃ QUA hiện ở màn luyện nói, và thời gian đã luyện trước đó khi tiếp tục buổi cũ (hàm thuần, có test
 * {@code ConversationHistoryTest}).
 *
 * <p>Server coi "tiếp tục" là một buổi MỚI nối vào buổi cũ ({@code resumedFromId}) để không chấm điểm và cộng phút hai lần. App ghép
 * các buổi trong chuỗi lại để người học thấy một cuộc trò chuyện liền mạch.</p>
 */
public final class ConversationHistory {

    /** Một buổi không thể dài hơn mức này (server giới hạn 45 phút); lâu hơn là do thoát ngang rồi mới được đóng. */
    static final long MAX_SESSION_SECONDS = 45 * 60;

    /** Một bong bóng: hoặc lời gia sư, hoặc lời người học (kèm thẻ sửa lỗi nếu có). */
    public static final class Entry {
        @NonNull
        public final String learnerText;
        @NonNull
        public final String aiText;
        @Nullable
        public final TutorCorrection correction;

        private Entry(@NonNull String learnerText, @NonNull String aiText, @Nullable TutorCorrection correction) {
            this.learnerText = learnerText;
            this.aiText = aiText;
            this.correction = correction;
        }

        @NonNull
        public static Entry tutor(@NonNull String text) {
            return new Entry("", text, null);
        }

        @NonNull
        public static Entry learner(@NonNull String text, @Nullable TutorCorrection correction) {
            return new Entry(text, "", correction);
        }
    }

    private ConversationHistory() {
    }

    /**
     * @param turns   các lượt của buổi cũ, cũ nhất trước
     * @param opening câu gia sư nói khi vào buổi tiếp tục; câu này đã nhắc lại lời đáp cuối nên không hiện lời đáp đó hai lần
     */
    @NonNull
    public static List<Entry> fromTurns(@NonNull List<AiTurn> turns, @Nullable String opening) {
        List<Entry> entries = new ArrayList<>();
        for (AiTurn turn : turns) {
            if (turn == null) {
                continue;
            }
            AiTurnView view = AiTurnView.from(turn);
            if (!view.learnerText.isEmpty()) {
                entries.add(Entry.learner(view.learnerText, view.correction));
            }
            if (!view.aiReply.isEmpty()) {
                entries.add(Entry.tutor(view.aiReply));
            }
        }
        if (!entries.isEmpty()) {
            String last = entries.get(entries.size() - 1).aiText;
            if (!last.isEmpty() && opening != null && squash(opening).endsWith(squash(last))) {
                entries.remove(entries.size() - 1);
            }
        }
        return entries;
    }

    private static String squash(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    /**
     * Số giây đã luyện trước buổi tiếp tục này.
     *
     * @param newestFirst các buổi cũ trong chuỗi, mới nhất trước
     * @param remembered  đồng hồ máy đã ghi khi rời buổi (đã gồm mọi buổi trước nó); 0 nếu máy này không ghi
     */
    public static long secondsBefore(@NonNull List<AiSession> newestFirst, @NonNull ToLongFunction<String> remembered) {
        long total = 0;
        for (AiSession session : newestFirst) {
            long saved = remembered.applyAsLong(session.id);
            if (saved > 0) {
                return total + saved;
            }
            total += estimate(session);
        }
        return total;
    }

    /** Máy không ghi lại: lấy giờ kết thúc trừ giờ bắt đầu nếu hợp lý, không thì lấy số giây đã nói. */
    private static long estimate(AiSession session) {
        if ("ENDED".equals(session.status) && session.startedAt != null && session.endedAt != null) {
            try {
                long seconds = Instant.parse(session.endedAt).getEpochSecond() - Instant.parse(session.startedAt).getEpochSecond();
                if (seconds >= 0 && seconds <= MAX_SESSION_SECONDS) {
                    return seconds;
                }
            } catch (DateTimeParseException ignored) {
                // giờ sai định dạng: dùng số giây nói
            }
        }
        return Math.max(0, session.speakingSeconds);
    }
}
