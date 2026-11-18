package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Theo dõi MỘT lượt nói đang chờ gia sư đáp trong một buổi (hàm thuần, có test {@code AiTurnTrackerTest}).
 *
 * <p>Server chỉ cho một lượt chờ tại một thời điểm, nhưng thứ tự đến của ACK, REPLY_SENTENCE và CORRECTION KHÔNG được bảo đảm (xử lý song song),
 * nên các sự kiện được khớp theo {@code turnIndex}, không theo thứ tự đến:</p>
 * <ul>
 *   <li>ACK mang {@code clientTurnId}: cho biết lượt vừa gửi có {@code turnIndex} nào.</li>
 *   <li>Lời đáp đến TRƯỚC ACK thì nhận nếu {@code turnIndex} lớn hơn lượt đã xong gần nhất (lượt đang chờ chính là lượt đó).</li>
 *   <li>Lời đáp của lượt cũ (đã xong hoặc đã bị ngắt) bị bỏ.</li>
 *   <li>Mỗi câu chỉ nhận một lần và đúng thứ tự (câu đến lặp hoặc cũ hơn bị bỏ).</li>
 *   <li>Thẻ sửa lỗi có thể đến muộn, sau cả khi lời đáp đã xong: được nhớ theo {@code turnIndex} và hỏi lại bằng {@link #correctionFor(int)}.</li>
 * </ul>
 */
public final class AiTurnTracker {

    private boolean waiting;
    @Nullable
    private String pendingClientTurnId;
    @Nullable
    private Integer currentTurn;
    private int lastEndedTurn = -1;
    private int nextSentence;
    private int lastUserTurn = -1;
    private final Map<Integer, TutorCorrection> corrections = new HashMap<>();

    /** Người học vừa gửi một lượt: từ giờ chờ gia sư đáp. */
    public void begin(@NonNull String clientTurnId) {
        waiting = true;
        pendingClientTurnId = clientTurnId;
        currentTurn = null;
        nextSentence = 0;
    }

    public boolean isWaiting() {
        return waiting;
    }

    /** Số thứ tự lượt của lượt người học gần nhất đã được server nhận (-1 nếu chưa có). */
    public int lastUserTurn() {
        return lastUserTurn;
    }

    /** ACK của lượt đang chờ. Trả true nếu khớp. */
    public boolean onAck(@NonNull AiEvent event) {
        if (!waiting || event.turnIndex == null || pendingClientTurnId == null || !pendingClientTurnId.equals(event.clientTurnId)) {
            return false;
        }
        currentTurn = event.turnIndex;
        lastUserTurn = event.turnIndex;
        return true;
    }

    /** Nhận một câu của lời đáp. Trả chữ để hiện và đọc, hoặc null nếu phải bỏ (lượt cũ, câu lặp, hoặc không còn chờ). */
    @Nullable
    public String onSentence(@NonNull AiEvent event) {
        if (event.text == null || event.index == null || !matchesCurrent(event.turnIndex)) {
            return null;
        }
        if (event.index < nextSentence) {
            return null;
        }
        nextSentence = event.index + 1;
        return event.text;
    }

    /** Hết lời đáp. Trả true nếu thuộc lượt đang chờ (khi đó hết chờ). */
    public boolean onEnd(@NonNull AiEvent event) {
        if (!matchesCurrent(event.turnIndex)) {
            return false;
        }
        finish(event.turnIndex);
        return true;
    }

    /** Gia sư không đáp được lượt này. Trả true nếu thuộc lượt đang chờ (khi đó hết chờ, người học nói lại được). */
    public boolean onError(@NonNull AiEvent event) {
        if (event.turnIndex == null) {
            // lỗi không gắn với lượt nào (hiếm): coi như lỗi của lượt đang chờ
            if (!waiting) {
                return false;
            }
            waiting = false;
            return true;
        }
        return onEnd(event);
    }

    /** Trả lời cho "Ngắt". Nếu đã hủy một lượt đang chờ thì hết chờ và các câu muộn của lượt đó bị bỏ. */
    public boolean onInterrupted(@NonNull AiEvent event) {
        if (!Boolean.TRUE.equals(event.cancelled)) {
            return false;
        }
        if (event.turnIndex != null) {
            lastEndedTurn = Math.max(lastEndedTurn, event.turnIndex);
        } else if (currentTurn != null) {
            lastEndedTurn = Math.max(lastEndedTurn, currentTurn);
        }
        waiting = false;
        return true;
    }

    /** Lượt vừa gửi KHÔNG được nhận (hết giới hạn buổi): không có ACK, thôi chờ. */
    public void onRejected() {
        waiting = false;
    }

    /** Nhớ thẻ sửa lỗi theo lượt. Trả số thứ tự lượt, hoặc -1 nếu sự kiện thiếu dữ liệu. */
    public int onCorrection(@NonNull AiEvent event) {
        if (event.turnIndex == null || event.original == null || event.corrected == null) {
            return -1;
        }
        corrections.put(event.turnIndex, new TutorCorrection(event.original, event.corrected,
                event.explanationVi == null ? "" : event.explanationVi));
        return event.turnIndex;
    }

    @Nullable
    public TutorCorrection correctionFor(int turnIndex) {
        return corrections.get(turnIndex);
    }

    private boolean matchesCurrent(@Nullable Integer turnIndex) {
        if (!waiting || turnIndex == null) {
            return false;
        }
        if (currentTurn != null) {
            return currentTurn.equals(turnIndex);
        }
        if (turnIndex <= lastEndedTurn) {
            return false;
        }
        currentTurn = turnIndex;
        return true;
    }

    private void finish(int turnIndex) {
        waiting = false;
        lastEndedTurn = Math.max(lastEndedTurn, turnIndex);
    }
}
