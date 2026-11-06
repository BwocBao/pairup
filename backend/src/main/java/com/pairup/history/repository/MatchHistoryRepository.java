package com.pairup.history.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Đọc lịch sử các buổi ghép cặp đã kết thúc của một người, mới nhất trước, bằng MỘT truy vấn nối năm bảng (buổi, người kia, thời lượng cuộc gọi,
 * cuộc trò chuyện, đánh giá của mình). Dùng JdbcTemplate thay vì JPA vì đây là truy vấn chỉ đọc nối nhiều bảng không có quan hệ khai báo trong entity,
 * và kết quả là các cột rời chứ không phải một entity.
 *
 * Phân trang theo MỐC THỜI GIAN bắt đầu (started_at) của dòng cuối trang trước: một người không thể ở hai buổi cùng lúc nên hai buổi của cùng một
 * người không bao giờ trùng giờ bắt đầu, dùng "nhỏ hơn" là đủ, không bỏ sót hay lặp dòng khi có buổi mới chèn vào đầu.
 */
@Repository
public class MatchHistoryRepository {

    /** Một dòng lịch sử, đúng thứ tự cột của truy vấn. {@code myRating} và {@code durationSeconds} có thể null. */
    public record Row(UUID sessionId, String topic, Instant startedAt, Instant endedAt, String endReason, Integer durationSeconds,
                      long peerId, String peerName, String peerAvatar, Long conversationId, String friendStatus, Long requestedBy,
                      Integer myRating) {
    }

    private static final String SELECT = """
            SELECT s.id, s.topic, s.started_at, s.ended_at, s.end_reason, cs.duration_seconds,
                   u.id AS peer_id, u.display_name, u.avatar_url,
                   c.id AS conversation_id, c.friend_status, c.requested_by,
                   CASE WHEN s.user_a_id = :me THEN s.rating_a ELSE s.rating_b END AS my_rating
            FROM match_session s
            JOIN users u ON u.id = CASE WHEN s.user_a_id = :me THEN s.user_b_id ELSE s.user_a_id END
            LEFT JOIN call_session cs ON cs.match_session_id = s.id
            LEFT JOIN conversation c ON c.pair_key = s.pair_key
            WHERE s.status = 'ENDED' AND (s.user_a_id = :me OR s.user_b_id = :me)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public MatchHistoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Trang đầu: các buổi đã kết thúc mới nhất của {@code me}, tối đa {@code limit} dòng. */
    public List<Row> first(long me, int limit) {
        return jdbc.query(SELECT + " ORDER BY s.started_at DESC LIMIT :limit",
                new MapSqlParameterSource("me", me).addValue("limit", limit), (rs, i) -> map(rs));
    }

    /** Các trang sau: những buổi bắt đầu TRƯỚC {@code before}. */
    public List<Row> before(long me, Instant before, int limit) {
        return jdbc.query(SELECT + " AND s.started_at < :before ORDER BY s.started_at DESC LIMIT :limit",
                new MapSqlParameterSource("me", me).addValue("before", Timestamp.from(before)).addValue("limit", limit), (rs, i) -> map(rs));
    }

    private static Row map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("topic"), rs.getTimestamp("started_at").toInstant(),
                rs.getTimestamp("ended_at").toInstant(), rs.getString("end_reason"), (Integer) rs.getObject("duration_seconds"),
                rs.getLong("peer_id"), rs.getString("display_name"), rs.getString("avatar_url"),
                (Long) rs.getObject("conversation_id"), rs.getString("friend_status"), (Long) rs.getObject("requested_by"),
                shortOrNull(rs.getObject("my_rating")));
    }

    /** Cột rating là SMALLINT: JDBC trả Short (hoặc null), đổi sang Integer cho gọn. */
    private static Integer shortOrNull(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
