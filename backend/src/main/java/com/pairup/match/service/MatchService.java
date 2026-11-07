package com.pairup.match.service;

import com.pairup.match.dto.MatchStateResponse;
import com.pairup.match.dto.SessionSummaryResponse;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Cửa vào của chức năng "Luyện với người (ghép cặp)" cho controller. KHÔNG có giao dịch bao ngoài, cố ý: vào hàng đợi phải commit xong
 * rồi mới đi tìm người (người khác cần thấy mình trong hàng đợi), và mỗi lần chốt cặp là một giao dịch riêng (xem MatchQueueService, MatchMaker, MatchPairer).
 */
@Service
public class MatchService {

    private final MatchQueueService queueService;
    private final MatchMaker maker;
    private final MatchSessionService sessionService;

    public MatchService(MatchQueueService queueService, MatchMaker maker, MatchSessionService sessionService) {
        this.queueService = queueService;
        this.maker = maker;
        this.sessionService = sessionService;
    }

    /**
     * BẤM TÌM BẠN LUYỆN: vào hàng đợi, rồi thử ghép ngay. Kết quả là trạng thái hiện tại: MATCHED (đã có người, kèm token vào phòng) hoặc WAITING
     * (chờ; khi tìm được app nhận MATCH_FOUND qua WebSocket). Bấm lặp lại vô hại.
     */
    public MatchStateResponse join(Long me) {
        MatchQueueService.Joined joined = queueService.join(me);
        if (joined == MatchQueueService.Joined.WAITING) {
            maker.tryMatch(me);
        }
        return sessionService.state(me);
    }

    /** HỦY TÌM. Hủy khi không chờ cũng không lỗi. Nếu trong lúc đó đã được ghép thì trả trạng thái MATCHED để app vào phòng, không bỏ sót. */
    public MatchStateResponse leave(Long me) {
        queueService.leave(me, MatchQueueService.Exit.CANCELLED);
        return sessionService.state(me);
    }

    /** NEXT: kết thúc buổi hiện tại (lý do NEXT) rồi vào hàng đợi tìm người khác. */
    public MatchStateResponse next(Long me, UUID sessionId) {
        sessionService.end(me, sessionId, MatchSessionService.NEXT);
        return join(me);
    }

    /** KẾT THÚC buổi (lý do END). */
    public SessionSummaryResponse end(Long me, UUID sessionId) {
        return sessionService.end(me, sessionId, MatchSessionService.END);
    }

    /** Báo mic / camera của mình trong buổi (xem MatchSessionService.updateMedia). */
    public void updateMedia(Long me, UUID sessionId, Boolean mic, Boolean camera) {
        sessionService.updateMedia(me, sessionId, mic, camera);
    }

    /** Đánh giá 👍 / 👎 sau buổi (xem MatchSessionService.rate). */
    public void rate(Long me, UUID sessionId, Integer rating) {
        sessionService.rate(me, sessionId, rating);
    }

    public MatchStateResponse current(Long me) {
        return sessionService.state(me);
    }
}
