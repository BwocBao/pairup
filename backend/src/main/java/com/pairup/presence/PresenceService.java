package com.pairup.presence;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * TRẠNG THÁI ONLINE giữa BẠN BÈ. Quy tắc: người A thấy người B đang online khi cả bốn điều kiện cùng đúng:
 *  1. A và B là bạn bè (cuộc trò chuyện có friend_status = FRIENDS), người lạ vừa ghép cặp KHÔNG thấy nhau online;
 *  2. B đang có kết nối WebSocket ({@link PresenceStore}); đây là "đang mở app", app ra nền thì ngắt kết nối nên hiện offline;
 *  3. B chưa tắt công tắc "Hiện trạng thái online" trong Cài đặt (user_preference.show_online, mặc định bật);
 *  4. A và B không chặn nhau (hai chiều).
 * Không có "hoạt động lần cuối": chủ ý không lưu và không hiện, để người khác không biết thói quen dùng app của mình.
 *
 * Truy vấn thẳng bằng JdbcTemplate: kết quả là tập mã người dùng, không cần entity, và mỗi hàm chỉ tốn một hoặc hai câu truy vấn cho cả danh sách.
 */
@Service
public class PresenceService {

    private final PresenceStore store;
    private final NamedParameterJdbcTemplate jdbc;

    public PresenceService(PresenceStore store, NamedParameterJdbcTemplate jdbc) {
        this.store = store;
        this.jdbc = jdbc;
    }

    /**
     * Trong số {@code userIds}, những người đang online VÀ cho phép hiện trạng thái (điều kiện 2 và 3). Người gọi tự bảo đảm điều kiện 1 và 4
     * (đã biết đây là bạn bè không bị chặn, ví dụ danh sách chat). Trả tập rỗng nếu đầu vào rỗng.
     */
    public Set<Long> visibleOnlineAmong(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Set.of();
        }
        Set<Long> online = userIds.stream().filter(store::isOnline).collect(Collectors.toCollection(HashSet::new));
        if (online.isEmpty()) {
            return Set.of();
        }
        // chỉ người ĐÃ tắt công tắc mới có dòng show_online = false; người chưa có dòng cài đặt coi như bật (mặc định)
        List<Long> hidden = jdbc.queryForList("SELECT user_id FROM user_preference WHERE user_id IN (:ids) AND NOT show_online",
                new MapSqlParameterSource("ids", online), Long.class);
        online.removeAll(hidden);
        return online;
    }

    /** Người này có đang hiện online với người khác không (điều kiện 2 và 3). */
    public boolean isVisiblyOnline(Long userId) {
        return !visibleOnlineAmong(List.of(userId)).isEmpty();
    }

    /** Mã các BẠN BÈ của {@code me}: đã là bạn (FRIENDS) và không chặn nhau theo chiều nào (điều kiện 1 và 4). */
    public List<Long> friendIdsOf(Long me) {
        return jdbc.queryForList("""
                SELECT f.friend_id FROM (
                    SELECT CASE WHEN c.user_a_id = :me THEN c.user_b_id ELSE c.user_a_id END AS friend_id
                    FROM conversation c
                    WHERE (c.user_a_id = :me OR c.user_b_id = :me) AND c.friend_status = 'FRIENDS'
                ) f
                WHERE NOT EXISTS (
                    SELECT 1 FROM blocked_user b
                    WHERE (b.blocker_id = :me AND b.blocked_id = f.friend_id) OR (b.blocker_id = f.friend_id AND b.blocked_id = :me))
                """, new MapSqlParameterSource("me", me), Long.class);
    }

    /** Các bạn bè của {@code me} đang online và hiện được cho mình thấy (đủ bốn điều kiện). */
    public Set<Long> onlineFriendsOf(Long me) {
        return visibleOnlineAmong(friendIdsOf(me));
    }

    /** Số bạn bè đang online (thẻ "N bạn luyện đang online" ở màn Mục tiêu hôm nay). */
    public long onlineFriendCount(Long me) {
        return onlineFriendsOf(me).size();
    }
}
