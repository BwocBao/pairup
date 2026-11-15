package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.AdminTestBase;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Admin quản lý chủ đề muốn nói của màn "Luyện với người": xem, thêm, sửa, ẩn/hiện, đổi thứ tự; app đọc danh sách ở GET /api/topics.
 * Bảng match_topic KHÔNG bị xóa giữa các test (không gắn với users), nên mỗi test chỉ động vào chủ đề do chính nó tạo (mã bắt đầu bằng TST) và
 * {@link #cleanUp()} xóa hết chúng, để 10 chủ đề có sẵn của migration luôn nguyên vẹn cho test khác.
 */
class AdminTopicTest extends AdminTestBase {

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from match_topic where code like 'TST%'");
    }

    private List<String> adminCodes(com.pairup.support.Api.Resp r) {
        return r.at("$.items[*].code");
    }

    private com.pairup.support.Api.Resp create(Account admin, String code, String name) {
        String json = "{\"code\":\"" + code + "\",\"name\":\"" + name + "\"}";
        return api.post("/api/admin/topics", json, admin.accessToken());
    }

    private com.pairup.support.Api.Resp update(Account admin, String code, String json) {
        return api.put("/api/admin/topics/" + code, json, admin.accessToken());
    }

    private long auditCount(String action, String code) {
        return jdbc.queryForObject("select count(*) from admin_action_log where action = ? and target_type = 'TOPIC' and target_id = ?", Long.class, action, code);
    }

    private List<String> publicCodes(Account user) {
        return api.get("/api/topics", user.accessToken()).at("$[*].code");
    }

    // ------------------------------------------------------------------ xem

    @Test
    @DisplayName("Admin xem đủ 10 chủ đề có sẵn theo thứ tự, mỗi chủ đề có tên, đang hiện và chưa ai chọn")
    void listSeededTopics() {
        var admin = newAdmin();

        var r = adminGet(admin, "/topics");

        assertThat(r.status()).isEqualTo(200);
        assertThat(adminCodes(r)).containsExactly("TECH", "WORK", "TRAVEL", "MUSIC", "MOVIES", "FOOD", "SPORTS", "STUDY", "HEALTH", "GAMES");
        assertThat(r.<String>at("$.items[0].name")).isEqualTo("Công nghệ");
        assertThat(r.<Integer>at("$.items[0].sortOrder")).isEqualTo(1);
        assertThat(r.<Boolean>at("$.items[0].active")).isTrue();
        assertThat(r.<Number>at("$.items[0].usersCount").longValue()).isZero();
    }

    @Test
    @DisplayName("Chỉ ADMIN dùng được: chưa đăng nhập 401, người dùng thường 403 (cả xem lẫn thêm, sửa, đổi thứ tự)")
    void adminOnly() {
        var user = newVerifiedAccount();

        assertThat(api.get("/api/admin/topics").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/topics", user.accessToken()).status()).isEqualTo(403);
        assertThat(create(user, "TST_X", "X").status()).isEqualTo(403);
        assertThat(update(user, "TECH", "{\"active\":false}").status()).isEqualTo(403);
        assertThat(api.post("/api/admin/topics/TECH/move", "{\"direction\":\"DOWN\"}", user.accessToken()).status()).isEqualTo(403);
        assertThat(jdbc.queryForObject("select active from match_topic where code = 'TECH'", Boolean.class)).isTrue();
    }

    // ------------------------------------------------------------------ thêm

    @Test
    @DisplayName("Thêm chủ đề: nằm cuối danh sách, hiện ngay ở app, người dùng chọn được, và ghi nhật ký")
    void createAppearsEverywhere() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        var r = create(admin, "TST_COOKING", "  Nấu ăn  ");

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.code")).isEqualTo("TST_COOKING");
        assertThat(r.<String>at("$.name")).as("tên được cắt khoảng trắng hai đầu").isEqualTo("Nấu ăn");
        assertThat(r.<Integer>at("$.sortOrder")).isEqualTo(11);
        assertThat(r.<Boolean>at("$.active")).isTrue();

        var pub = api.get("/api/topics", user.accessToken());
        assertThat(pub.<List<String>>at("$[*].code")).hasSize(11).endsWith("TST_COOKING");
        assertThat(pub.<String>at("$[10].name")).isEqualTo("Nấu ăn");

        var save = api.put("/api/match/preferences", "{\"topics\":[\"TST_COOKING\"]}", user.accessToken());
        assertThat(save.status()).as("chủ đề admin vừa thêm chọn được ngay").isEqualTo(200);
        assertThat(save.<List<String>>at("$.topics")).containsExactly("TST_COOKING");

        var row = jdbc.queryForMap("select admin_id, detail ->> 'reason' as reason from admin_action_log where action = 'CREATE_TOPIC'");
        assertThat(((Number) row.get("admin_id")).longValue()).isEqualTo(userId(admin.email()));
        assertThat((String) row.get("reason")).contains("Nấu ăn");
        assertThat(auditCount("CREATE_TOPIC", "TST_COOKING")).isEqualTo(1);
    }

    @Test
    @DisplayName("Thêm chủ đề sai thì 400 và không tạo gì: mã sai định dạng, tên rỗng hoặc quá dài")
    void createValidation() {
        var admin = newAdmin();

        for (String badCode : List.of("tst_lower", "T", "1TST", "TST-DASH", "TST " + "A", "TST_" + "A".repeat(30))) {
            var r = create(admin, badCode, "Tên");
            assertThat(r.status()).as("mã %s", badCode).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(create(admin, "TST_A", "   ").status()).isEqualTo(400);
        assertThat(create(admin, "TST_A", "x".repeat(61)).status()).isEqualTo(400);
        assertThat(api.post("/api/admin/topics", "{}", admin.accessToken()).status()).isEqualTo(400);

        assertThat(jdbc.queryForObject("select count(*) from match_topic", Integer.class)).isEqualTo(10);
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action = 'CREATE_TOPIC'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Trùng mã thì 409 TOPIC_CODE_EXISTS (cả với 10 chủ đề có sẵn) và không ghi nhật ký")
    void createDuplicate() {
        var admin = newAdmin();

        var first = create(admin, "TST_DUP", "Một");
        assertThat(first.status()).isEqualTo(201);

        var dup = create(admin, "TST_DUP", "Hai");
        assertThat(dup.status()).isEqualTo(409);
        assertThat(dup.code()).isEqualTo("TOPIC_CODE_EXISTS");
        var seeded = create(admin, "TECH", "Công nghệ khác");
        assertThat(seeded.status()).isEqualTo(409);

        assertThat(jdbc.queryForObject("select name from match_topic where code = 'TST_DUP'", String.class)).isEqualTo("Một");
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action = 'CREATE_TOPIC'", Integer.class)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ sửa, ẩn, hiện

    @Test
    @DisplayName("Đổi tên: lưu, hiện ở app, ghi UPDATE_TOPIC kèm tên cũ và mới; mã và thứ tự không đổi")
    void rename() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        create(admin, "TST_REN", "Cũ");

        var r = update(admin, "TST_REN", "{\"name\":\"Mới\"}");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.code")).isEqualTo("TST_REN");
        assertThat(r.<String>at("$.name")).isEqualTo("Mới");
        assertThat(r.<Integer>at("$.sortOrder")).isEqualTo(11);
        assertThat(api.get("/api/topics", user.accessToken()).<String>at("$[10].name")).isEqualTo("Mới");
        String reason = jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'UPDATE_TOPIC'", String.class);
        assertThat(reason).contains("Cũ").contains("Mới");
    }

    @Test
    @DisplayName("Ẩn chủ đề: biến khỏi app, không chọn thêm được, người đã chọn trước vẫn giữ trong bộ lọc; hiện lại thì chọn lại được; mỗi lần ghi một dòng nhật ký")
    void hideAndShow() {
        var admin = newAdmin();
        var early = newVerifiedAccount();
        var late = newVerifiedAccount();
        create(admin, "TST_HID", "Sẽ ẩn");
        assertThat(api.put("/api/match/preferences", "{\"topics\":[\"TST_HID\"]}", early.accessToken()).status()).isEqualTo(200);

        var hidden = update(admin, "TST_HID", "{\"active\":false}");

        assertThat(hidden.status()).isEqualTo(200);
        assertThat(hidden.<Boolean>at("$.active")).isFalse();
        assertThat(hidden.<Number>at("$.usersCount").longValue()).as("một người đang lưu chủ đề này").isEqualTo(1);
        assertThat(publicCodes(late)).doesNotContain("TST_HID").hasSize(10);
        assertThat(adminCodes(adminGet(admin, "/topics"))).as("admin vẫn thấy chủ đề đã ẩn").contains("TST_HID");
        var reject = api.put("/api/match/preferences", "{\"topics\":[\"TST_HID\"]}", late.accessToken());
        assertThat(reject.status()).isEqualTo(400);
        assertThat(reject.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(api.get("/api/match/preferences", early.accessToken()).<List<String>>at("$.topics")).as("người chọn trước giữ nguyên").containsExactly("TST_HID");
        assertThat(auditCount("HIDE_TOPIC", "TST_HID")).isEqualTo(1);

        var shown = update(admin, "TST_HID", "{\"active\":true}");
        assertThat(shown.<Boolean>at("$.active")).isTrue();
        assertThat(publicCodes(late)).contains("TST_HID");
        assertThat(api.put("/api/match/preferences", "{\"topics\":[\"TST_HID\"]}", late.accessToken()).status()).isEqualTo(200);
        assertThat(auditCount("SHOW_TOPIC", "TST_HID")).isEqualTo(1);
    }

    @Test
    @DisplayName("Sửa mà không có gì khác giá trị cũ thì không ghi nhật ký; không gửi trường nào thì 400; chủ đề lạ thì 404")
    void updateNoOpAndErrors() {
        var admin = newAdmin();
        create(admin, "TST_NOP", "Giữ");

        assertThat(update(admin, "TST_NOP", "{\"name\":\"Giữ\",\"active\":true}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action <> 'CREATE_TOPIC'", Integer.class)).isZero();

        var empty = update(admin, "TST_NOP", "{}");
        assertThat(empty.status()).isEqualTo(400);
        assertThat(empty.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(update(admin, "TST_NOP", "{\"name\":\"\"}").status()).as("tên rỗng").isEqualTo(400);
        var unknown = update(admin, "TST_NONE", "{\"active\":false}");
        assertThat(unknown.status()).isEqualTo(404);
        assertThat(unknown.code()).isEqualTo("TOPIC_NOT_FOUND");
    }

    // ------------------------------------------------------------------ đổi thứ tự

    @Test
    @DisplayName("Đổi thứ tự: dời lên/xuống đổi chỗ với chủ đề liền kề, thứ tự luôn 1..n không trùng, app đổi theo, ghi MOVE_TOPIC")
    void moveSwapsNeighbours() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        create(admin, "TST_M1", "M1");
        create(admin, "TST_M2", "M2");

        var up = api.post("/api/admin/topics/TST_M2/move", "{\"direction\":\"UP\"}", admin.accessToken());

        assertThat(up.status()).isEqualTo(200);
        assertThat(adminCodes(up)).endsWith("TST_M2", "TST_M1");
        assertThat(up.<List<Integer>>at("$.items[*].sortOrder")).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        assertThat(publicCodes(user)).endsWith("TST_M2", "TST_M1");
        assertThat(auditCount("MOVE_TOPIC", "TST_M2")).isEqualTo(1);

        var down = api.post("/api/admin/topics/TST_M2/move", "{\"direction\":\"DOWN\"}", admin.accessToken());
        assertThat(adminCodes(down)).endsWith("TST_M1", "TST_M2");
        assertThat(auditCount("MOVE_TOPIC", "TST_M2")).isEqualTo(2);
    }

    @Test
    @DisplayName("Dời lên ở đầu hoặc xuống ở cuối thì không đổi gì và không ghi nhật ký; direction sai 400; chủ đề lạ 404")
    void moveEdgesAndErrors() {
        var admin = newAdmin();
        var before = adminCodes(adminGet(admin, "/topics"));

        assertThat(adminCodes(api.post("/api/admin/topics/TECH/move", "{\"direction\":\"UP\"}", admin.accessToken()))).isEqualTo(before);
        assertThat(adminCodes(api.post("/api/admin/topics/GAMES/move", "{\"direction\":\"DOWN\"}", admin.accessToken()))).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log", Integer.class)).isZero();

        var bad = api.post("/api/admin/topics/TECH/move", "{\"direction\":\"LEFT\"}", admin.accessToken());
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(api.post("/api/admin/topics/TECH/move", "{}", admin.accessToken()).status()).isEqualTo(400);
        var unknown = api.post("/api/admin/topics/TST_NONE/move", "{\"direction\":\"UP\"}", admin.accessToken());
        assertThat(unknown.status()).isEqualTo(404);
        assertThat(unknown.code()).isEqualTo("TOPIC_NOT_FOUND");
    }

    // ------------------------------------------------------------------ nhật ký

    @Test
    @DisplayName("Trang Nhật ký lọc được theo hành động chủ đề mới (CREATE_TOPIC, HIDE_TOPIC...)")
    void logsCanFilterTopicActions() {
        var admin = newAdmin();
        create(admin, "TST_LOG", "Log");
        update(admin, "TST_LOG", "{\"active\":false}");

        var created = adminGet(admin, "/logs?action=CREATE_TOPIC");
        assertThat(created.status()).isEqualTo(200);
        assertThat(created.<List<String>>at("$.items[*].targetId")).containsExactly("TST_LOG");
        assertThat(created.<List<String>>at("$.items[*].targetType")).containsExactly("TOPIC");
        assertThat(adminGet(admin, "/logs?action=HIDE_TOPIC").<List<String>>at("$.items[*].action")).containsExactly("HIDE_TOPIC");
    }
}
