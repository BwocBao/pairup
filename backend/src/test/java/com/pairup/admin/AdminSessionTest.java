package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.AdminTestBase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Các phiên gần đây của admin: buổi ghép cặp và cuộc gọi bạn bè gộp một danh sách. */
class AdminSessionTest extends AdminTestBase {

    private List<String> ids(com.pairup.support.Api.Resp r) {
        return r.at("$.items[*].id");
    }

    @Test
    @DisplayName("Gộp buổi ghép cặp và cuộc gọi bạn bè, mới bắt đầu nhất trước (xen kẽ đúng thứ tự thời gian)")
    void mergedNewestFirst() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        UUID m1 = matchSession(a, b, "ENDED", "NEXT", null, null, ago(5), 600, "TRAVEL");
        UUID d1 = directCall(a, b, "ENDED", ago(3), 240);
        UUID m2 = matchSession(a, b, "ACTIVE", null, null, null, ago(1), 0, null);

        var r = adminGet(admin, "/sessions");

        assertThat(r.status()).isEqualTo(200);
        assertThat(ids(r)).containsExactly(m2.toString(), d1.toString(), m1.toString());
        assertThat(r.<List<String>>at("$.items[*].kind")).containsExactly("MATCH", "DIRECT", "MATCH");
        assertThat(r.<Number>at("$.total").longValue()).isEqualTo(3);
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Mỗi dòng đủ thông tin: người tham gia, trạng thái, lý do kết thúc, chủ đề, thời gian và thời lượng; cuộc gọi bạn bè người thứ nhất là người gọi")
    void fields() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        UUID match = matchSession(a, b, "ENDED", "NEXT", null, null, ago(5), 600, "TRAVEL");
        UUID direct = directCall(b, a, "ENDED", ago(2), 240);

        var r = adminGet(admin, "/sessions");

        assertThat(r.<String>at("$.items[0].id")).isEqualTo(direct.toString());
        assertThat(r.<String>at("$.items[0].kind")).isEqualTo("DIRECT");
        assertThat(r.<String>at("$.items[0].status")).isEqualTo("ENDED");
        assertThat(r.<Object>at("$.items[0].endReason")).isNull();
        assertThat(r.<Object>at("$.items[0].topic")).isNull();
        assertThat(r.<String>at("$.items[0].first.email")).as("người gọi").isEqualTo(b.email());
        assertThat(r.<String>at("$.items[0].second.email")).as("người được gọi").isEqualTo(a.email());
        assertThat(r.<Integer>at("$.items[0].durationSeconds")).isEqualTo(240);
        assertThat(r.<String>at("$.items[0].endedAt")).isNotBlank();

        assertThat(r.<String>at("$.items[1].id")).isEqualTo(match.toString());
        assertThat(r.<String>at("$.items[1].endReason")).isEqualTo("NEXT");
        assertThat(r.<String>at("$.items[1].topic")).isEqualTo("TRAVEL");
        assertThat(r.<Integer>at("$.items[1].durationSeconds")).isEqualTo(600);
        assertThat(r.<String>at("$.items[1].first.displayName")).isNotBlank();
        assertThat(r.<Number>at("$.items[1].first.id").longValue()).isEqualTo(Math.min(userId(a.email()), userId(b.email())));
    }

    @Test
    @DisplayName("Phiên chưa kết thúc hoặc chưa vào phòng gọi: endedAt và durationSeconds là null")
    void unfinishedSession() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        matchSession(a, b, "ACTIVE", null, null, null, ago(1), null, null);

        var r = adminGet(admin, "/sessions");

        assertThat(r.<String>at("$.items[0].status")).isEqualTo("ACTIVE");
        assertThat(r.<Object>at("$.items[0].endedAt")).isNull();
        assertThat(r.<Object>at("$.items[0].durationSeconds")).isNull();
    }

    @Test
    @DisplayName("Lọc theo loại, trạng thái và người tham gia (cả hai vai)")
    void filters() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        UUID match = matchSession(a, b, "ENDED", "END", null, null, ago(6), 100, null);
        UUID active = matchSession(a, c, "ACTIVE", null, null, null, ago(4), null, null);
        UUID missed = directCall(c, b, "EXPIRED", ago(2), null);

        assertThat(ids(adminGet(admin, "/sessions?kind=MATCH"))).containsExactly(active.toString(), match.toString());
        assertThat(ids(adminGet(admin, "/sessions?kind=DIRECT"))).containsExactly(missed.toString());
        assertThat(ids(adminGet(admin, "/sessions?status=ACTIVE"))).containsExactly(active.toString());
        assertThat(ids(adminGet(admin, "/sessions?status=EXPIRED"))).containsExactly(missed.toString());
        assertThat(ids(adminGet(admin, "/sessions?userId=" + userId(c.email())))).containsExactly(missed.toString(), active.toString());
        assertThat(ids(adminGet(admin, "/sessions?userId=" + userId(b.email()) + "&kind=MATCH"))).containsExactly(match.toString());
        assertThat(adminGet(admin, "/sessions?userId=" + userId(c.email())).<Number>at("$.total").longValue()).isEqualTo(2);
    }

    @Test
    @DisplayName("Phân trang: page từ 0, hasMore đúng, không trùng và không sót giữa các trang")
    void pagination() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            all.add((i % 2 == 0 ? matchSession(a, b, "ENDED", "END", null, null, ago(10 - i), 60, null) : directCall(a, b, "ENDED", ago(10 - i), 60)).toString());
        }

        var p0 = adminGet(admin, "/sessions?limit=2&page=0");
        var p1 = adminGet(admin, "/sessions?limit=2&page=1");
        var p2 = adminGet(admin, "/sessions?limit=2&page=2");

        assertThat(p0.<Boolean>at("$.hasMore")).isTrue();
        assertThat(p2.<Boolean>at("$.hasMore")).isFalse();
        List<String> seen = new ArrayList<>(ids(p0));
        seen.addAll(ids(p1));
        seen.addAll(ids(p2));
        java.util.Collections.reverse(all);
        assertThat(seen).containsExactlyElementsOf(all);
        assertThat(p1.<Number>at("$.total").longValue()).isEqualTo(5);
    }

    @Test
    @DisplayName("Tham số sai thì 400 VALIDATION_ERROR; chưa có phiên nào thì danh sách rỗng")
    void validation() {
        var admin = newAdmin();

        for (String bad : new String[] {"?limit=0", "?limit=101", "?page=-1", "?kind=RANDOM", "?status=DONE", "?userId=abc"}) {
            assertThat(adminGet(admin, "/sessions" + bad).status()).as(bad).isEqualTo(400);
        }
        assertThat(adminGet(admin, "/sessions?limit=0").code()).isEqualTo("VALIDATION_ERROR");
        var empty = adminGet(admin, "/sessions");
        assertThat(empty.<List<Object>>at("$.items")).isEmpty();
        assertThat(empty.<Number>at("$.total").longValue()).isZero();
    }

    @Test
    @DisplayName("Chưa đăng nhập 401, người dùng thường 403")
    void authorization() {
        var user = newVerifiedAccount();

        assertThat(api.get("/api/admin/sessions").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/sessions", user.accessToken()).status()).isEqualTo(403);
    }
}
