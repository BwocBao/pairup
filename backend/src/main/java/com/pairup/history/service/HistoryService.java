package com.pairup.history.service;

import com.pairup.chat.dto.PeerResponse;
import com.pairup.common.error.ApiException;
import com.pairup.history.dto.MatchHistoryItemResponse;
import com.pairup.history.dto.MatchHistoryPageResponse;
import com.pairup.history.repository.MatchHistoryRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lịch sử các buổi luyện với NGƯỜI (ghép ngẫu nhiên) đã kết thúc. Lịch sử luyện với AI thuộc Module 4. Các cuộc gọi với bạn bè
 * không nằm ở đây (chúng có trong số phút của màn Tiến bộ nhưng không phải "buổi ghép cặp").
 */
@Service
public class HistoryService {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 50;

    private final MatchHistoryRepository repository;

    public HistoryService(MatchHistoryRepository repository) {
        this.repository = repository;
    }

    /**
     * Một trang lịch sử. Lấy {@code limit + 1} dòng để biết còn trang cũ hơn không (hasMore) mà không phải đếm; dòng thừa bị bỏ.
     * {@code before} rỗng là trang đầu, có giá trị là các buổi bắt đầu trước mốc đó.
     */
    @Transactional(readOnly = true)
    public MatchHistoryPageResponse matches(Long me, Instant before, Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "limit từ 1 đến " + MAX_LIMIT);
        }
        List<MatchHistoryRepository.Row> rows = before == null ? repository.first(me, size + 1) : repository.before(me, before, size + 1);
        boolean hasMore = rows.size() > size;
        List<MatchHistoryItemResponse> items = rows.stream().limit(size).map(r -> toItem(r, me)).toList();
        return new MatchHistoryPageResponse(items, hasMore);
    }

    private static MatchHistoryItemResponse toItem(MatchHistoryRepository.Row r, Long me) {
        return new MatchHistoryItemResponse(r.sessionId(), new PeerResponse(r.peerId(), r.peerName(), r.peerAvatar()), r.topic(), r.startedAt(),
                r.endedAt(), r.durationSeconds(), r.endReason(), r.conversationId(), friendStatusFor(r.friendStatus(), r.requestedBy(), me), r.myRating());
    }

    /**
     * Cột friend_status trong bảng là NONE, REQUESTED hoặc FRIENDS (REQUESTED không nói ai gửi), còn API chat trả REQUEST_SENT / REQUEST_RECEIVED theo
     * góc nhìn của người hỏi. Đổi cho cùng cách với danh sách cuộc trò chuyện: REQUESTED do chính mình gửi là REQUEST_SENT, do người kia gửi là REQUEST_RECEIVED.
     */
    private static String friendStatusFor(String column, Long requestedBy, Long me) {
        if (column == null) {
            return null;
        }
        if ("REQUESTED".equals(column)) {
            return me.equals(requestedBy) ? "REQUEST_SENT" : "REQUEST_RECEIVED";
        }
        return column;
    }
}
