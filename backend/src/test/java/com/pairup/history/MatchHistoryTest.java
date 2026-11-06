package com.pairup.history;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Lịch sử các buổi luyện với người: GET /api/history/matches. Buổi ghép cặp được dựng thẳng bằng SQL để chủ động thời gian, đánh giá và thời lượng. */
class MatchHistoryTest extends ChatTestBase {

    // ------------------------------------------------------------------ hàm hỗ trợ

    private Api.Resp history(Account a, String query) {
        return api.get("/api/history/matches" + query, a.accessToken());
    }

    private Api.Resp history(Account a) {
        return history(a, "");
    }

    private static Instant ago(long hours) {
        return Instant.now().truncatedTo(ChronoUnit.MICROS).minus(hours, ChronoUnit.HOURS);
    }

    /**
     * Một buổi ghép cặp giữa {@code a} (user_a) và {@code b} (user_b). {@code durationSeconds} = null nghĩa là không có phòng gọi (call_session).
     * Buổi ENDED kết thúc 10 phút sau khi bắt đầu.
     */
    private UUID session(Account a, Account b, String status, String endReason, Integer ratingA, Integer ratingB, Instant startedAt,
                         Integer durationSeconds, String topic) {
        UUID id = UUID.randomUUID();
        long x = userId(a.email());
        long y = userId(b.email());
        Instant endedAt = "ENDED".equals(status) ? startedAt.plus(10, ChronoUnit.MINUTES) : null;
        jdbc.update("insert into match_session (id, user_a_id, user_b_id, pair_key, topic, status, end_reason, rating_a, rating_b, started_at, ended_at)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, x, y, Math.min(x, y) + ":" + Math.max(x, y), topic, status, endReason,
                ratingA, ratingB, Timestamp.from(startedAt), endedAt == null ? null : Timestamp.from(endedAt));
        if (durationSeconds != null) {
            jdbc.update("insert into call_session (id, kind, match_session_id, sdk_channel, started_at, ended_at, duration_seconds) values (?, 'MATCH', ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), id, "pu" + id.toString().replace("-", ""), Timestamp.from(startedAt),
                    endedAt == null ? null : Timestamp.from(endedAt), durationSeconds);
        }
        return id;
    }

    // ------------------------------------------------------------------ nội dung

    @Test
    @DisplayName("Chưa luyện với ai: danh sách rỗng, không còn trang nào")
    void emptyHistory() {
        var a = newVerifiedAccount();

        var r = history(a);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<Object>>at("$.items")).isEmpty();
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Mỗi buổi có người kia, chủ đề, giờ, thời lượng thật, lý do kết thúc, cuộc trò chuyện và đánh giá của CHÍNH MÌNH; mới nhất ở đầu")
    void itemFieldsAndOrder() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        UUID older = session(a, b, "ENDED", "END", 1, -1, ago(3), 500, "TRAVEL");
        UUID newer = session(a, b, "ENDED", "NEXT", null, null, ago(1), null, null);

        var mine = history(a);

        assertThat(mine.<List<String>>at("$.items[*].sessionId")).containsExactly(newer.toString(), older.toString());
        assertThat(mine.<Number>at("$.items[0].peer.id").longValue()).isEqualTo(userId(b.email()));
        assertThat(mine.<String>at("$.items[0].peer.displayName")).isEqualTo("Ten Test");
        assertThat(mine.<Object>at("$.items[0].topic")).isNull();
        assertThat(mine.<Object>at("$.items[0].durationSeconds")).as("không có phòng gọi thì không đo được").isNull();
        assertThat(mine.<String>at("$.items[0].endReason")).isEqualTo("NEXT");
        assertThat(mine.<Object>at("$.items[0].myRating")).isNull();
        assertThat(mine.<Number>at("$.items[0].conversationId").longValue()).isEqualTo(conv);
        assertThat(mine.<String>at("$.items[0].friendStatus")).isEqualTo("NONE");
        assertThat(mine.<String>at("$.items[1].topic")).isEqualTo("TRAVEL");
        assertThat(mine.<Integer>at("$.items[1].durationSeconds")).isEqualTo(500);
        assertThat(mine.<String>at("$.items[1].endReason")).isEqualTo("END");
        assertThat(mine.<Integer>at("$.items[1].myRating")).as("a chấm 👍 buổi cũ").isEqualTo(1);
        assertThat(mine.<String>at("$.items[1].startedAt")).isNotBlank();
        assertThat(mine.<String>at("$.items[1].endedAt")).isNotBlank();

        var theirs = history(b);
        assertThat(theirs.<Number>at("$.items[0].peer.id").longValue()).as("b thấy a là người kia").isEqualTo(userId(a.email()));
        assertThat(theirs.<Integer>at("$.items[1].myRating")).as("b chấm 👎 buổi cũ, không phải điểm của a").isEqualTo(-1);
    }

    @Test
    @DisplayName("Buổi còn đang diễn ra chưa nằm trong lịch sử")
    void activeSessionsAreExcluded() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        openConv(a, b);
        session(a, b, "ACTIVE", null, null, null, ago(1), 0, null);

        assertThat(history(a).<List<Object>>at("$.items")).isEmpty();
    }

    @Test
    @DisplayName("Chỉ thấy buổi của chính mình, không thấy buổi của hai người khác")
    void onlyMySessions() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        openConv(a, b);
        session(a, b, "ENDED", "END", null, null, ago(2), 300, null);

        assertThat(history(a).<List<Object>>at("$.items")).hasSize(1);
        assertThat(history(c).<List<Object>>at("$.items")).isEmpty();
    }

    @Test
    @DisplayName("Trạng thái bạn bè theo góc nhìn của người hỏi: NONE, REQUEST_SENT / REQUEST_RECEIVED, FRIENDS")
    void friendStatusFollowsViewer() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        session(a, b, "ENDED", "END", null, null, ago(1), 300, null);
        assertThat(history(a).<String>at("$.items[0].friendStatus")).isEqualTo("NONE");

        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(history(a).<String>at("$.items[0].friendStatus")).isEqualTo("REQUEST_SENT");
        assertThat(history(b).<String>at("$.items[0].friendStatus")).isEqualTo("REQUEST_RECEIVED");

        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        assertThat(history(a).<String>at("$.items[0].friendStatus")).isEqualTo("FRIENDS");
        assertThat(history(b).<String>at("$.items[0].friendStatus")).isEqualTo("FRIENDS");
    }

    // ------------------------------------------------------------------ phân trang

    @Test
    @DisplayName("Phân trang bằng before = giờ bắt đầu của buổi cuối trang trước: đủ năm buổi, không trùng, không sót, hasMore đúng")
    void pagination() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        openConv(a, b);
        List<UUID> ids = new ArrayList<>();
        for (int hoursAgo = 5; hoursAgo >= 1; hoursAgo--) {
            ids.add(session(a, b, "ENDED", "END", null, null, ago(hoursAgo), 300, null));      // cũ nhất trước, nên ids[4] là buổi mới nhất
        }

        var page1 = history(a, "?limit=2");
        assertThat(page1.<List<String>>at("$.items[*].sessionId")).containsExactly(ids.get(4).toString(), ids.get(3).toString());
        assertThat(page1.<Boolean>at("$.hasMore")).isTrue();

        var page2 = history(a, "?limit=2&before=" + page1.<String>at("$.items[1].startedAt"));
        assertThat(page2.<List<String>>at("$.items[*].sessionId")).containsExactly(ids.get(2).toString(), ids.get(1).toString());
        assertThat(page2.<Boolean>at("$.hasMore")).isTrue();

        var page3 = history(a, "?limit=2&before=" + page2.<String>at("$.items[1].startedAt"));
        assertThat(page3.<List<String>>at("$.items[*].sessionId")).containsExactly(ids.get(0).toString());
        assertThat(page3.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Đúng bằng số buổi một trang thì hasMore là false (không báo còn trang trống)")
    void exactPageHasNoMore() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        openConv(a, b);
        session(a, b, "ENDED", "END", null, null, ago(2), 300, null);
        session(a, b, "ENDED", "END", null, null, ago(1), 300, null);

        var r = history(a, "?limit=2");

        assertThat(r.<List<Object>>at("$.items")).hasSize(2);
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("limit ngoài khoảng 1 đến 50 hoặc before không phải giờ thì 400 VALIDATION_ERROR")
    void validation() {
        var a = newVerifiedAccount();

        for (String bad : new String[] {"?limit=0", "?limit=51", "?limit=-1", "?limit=abc", "?before=hom-qua"}) {
            var r = history(a, bad);
            assertThat(r.status()).as(bad).isEqualTo(400);
        }
        assertThat(history(a, "?limit=0").code()).isEqualTo("VALIDATION_ERROR");
        assertThat(history(a, "?limit=50").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Chưa đăng nhập thì 401")
    void requiresLogin() {
        assertThat(api.get("/api/history/matches").status()).isEqualTo(401);
    }
}
