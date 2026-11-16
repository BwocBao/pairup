package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.AdminTestBase;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Admin quản lý kịch bản luyện với gia sư AI: xem, thêm, sửa, ẩn/hiện; app đọc bản rút gọn ở GET /api/ai/scenarios.
 * Bảng scenario KHÔNG bị xóa giữa các test (không gắn với users), nên mỗi test chỉ động vào kịch bản do chính nó tạo (mã bắt đầu bằng tst_) và
 * {@link #cleanUp()} xóa hết chúng, để 36 kịch bản có sẵn của migration luôn nguyên vẹn cho test khác.
 */
class AdminScenarioTest extends AdminTestBase {

    @AfterEach
    void cleanUp() {
        // mã "tst" (3 ký tự, ca kiểm tra biên) và mọi mã dạng tst_...; không đụng 36 kịch bản có sẵn
        jdbc.update("delete from scenario where id ~ '^tst(_|$)'");
    }

    /** Thân yêu cầu hợp lệ; {@code overrides} ghi đè từng trường, giá trị null nghĩa là bỏ hẳn trường đó khỏi JSON. */
    private static String body(Map<String, Object> overrides) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "tst_taxi");
        m.put("title", "Booking a taxi");
        m.put("level", "A2");
        m.put("goals", List.of("DAILY", "TRAVEL"));
        m.put("role", "a taxi driver");
        m.put("setting", "The learner needs a taxi to get to the airport.");
        m.put("learnerGoal", "Say where you want to go and ask about the price.");
        m.put("openingLine", "Hello! Where would you like to go?");
        m.put("suggestedPhrases", List.of("To the airport, please.", "How much will it cost?", "Please stop here."));
        m.put("estimatedMinutes", "3-5");
        m.putAll(overrides);
        List<Object> kv = new ArrayList<>();
        m.forEach((k, v) -> {
            if (v != null) {
                kv.add(k);
                kv.add(v);
            }
        });
        return Json.of(kv.toArray());
    }

    private static Map<String, Object> with(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private Api.Resp create(Account admin, Map<String, Object> overrides) {
        return api.post("/api/admin/scenarios", body(overrides), admin.accessToken());
    }

    private Api.Resp update(Account admin, String id, String json) {
        return api.put("/api/admin/scenarios/" + id, json, admin.accessToken());
    }

    private long auditCount(String action, String id) {
        return jdbc.queryForObject("select count(*) from admin_action_log where action = ? and target_type = 'SCENARIO' and target_id = ?", Long.class, action, id);
    }

    private int total() {
        return jdbc.queryForObject("select count(*) from scenario", Integer.class);
    }

    /** Kịch bản có hiện cho người dùng thường (tìm theo mã trong danh sách tìm kiếm) không. */
    private List<String> publicIds(Account user) {
        return api.get("/api/ai/scenarios", user.accessToken()).at("$[*].id");
    }

    // ------------------------------------------------------------------ xem và quyền

    @Test
    @DisplayName("Admin xem đủ 36 kịch bản có sẵn, mức khó tăng dần, mỗi kịch bản có đủ các trường kể cả vai AI, câu mở đầu, mẫu câu")
    void listSeededScenarios() {
        var admin = newAdmin();

        var r = adminGet(admin, "/scenarios");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<String>>at("$.items[*].id")).hasSize(36);
        assertThat(r.<List<String>>at("$.items[*].level")).isSorted();
        List<Map<String, Object>> found = r.at("$.items[?(@.id=='introducing_yourself')]");
        assertThat(found).hasSize(1);
        var s = found.get(0);
        assertThat(s.get("title")).isEqualTo("Introducing yourself");
        assertThat(s.get("level")).isEqualTo("A1");
        assertThat((List<Object>) s.get("goals")).containsExactly("DAILY");
        assertThat((String) s.get("role")).isNotBlank();
        assertThat((String) s.get("openingLine")).startsWith("Hi!");
        assertThat((List<Object>) s.get("suggestedPhrases")).hasSize(4).first().isEqualTo("My name is...");
        assertThat(s.get("estimatedMinutes")).isEqualTo("3-5");
        assertThat(s.get("active")).isEqualTo(true);
    }

    @Test
    @DisplayName("Danh sách admin có cả kịch bản đã ẩn (người dùng thường không thấy)")
    void listIncludesHidden() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        assertThat(create(admin, with("active", false)).status()).isEqualTo(201);

        assertThat(adminGet(admin, "/scenarios").<List<String>>at("$.items[*].id")).hasSize(37).contains("tst_taxi");
        assertThat(publicIds(user)).hasSize(36).doesNotContain("tst_taxi");
    }

    @Test
    @DisplayName("Chỉ ADMIN dùng được: chưa đăng nhập 401, người dùng thường 403 (cả xem, thêm, sửa)")
    void adminOnly() {
        var user = newVerifiedAccount();

        assertThat(api.get("/api/admin/scenarios").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/scenarios", user.accessToken()).status()).isEqualTo(403);
        assertThat(create(user, with()).status()).isEqualTo(403);
        assertThat(update(user, "ordering_food", "{\"active\":false}").status()).isEqualTo(403);
        assertThat(total()).isEqualTo(36);
        assertThat(jdbc.queryForObject("select active from scenario where id = 'ordering_food'", Boolean.class)).isTrue();
    }

    // ------------------------------------------------------------------ thêm

    @Test
    @DisplayName("Thêm kịch bản: có đủ trường, hiện ngay ở app (tìm được, gợi ý được) và ghi nhật ký")
    void createAppearsEverywhere() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        var r = create(admin, with("title", "  Booking a taxi  ", "setting", "  The learner needs a taxi.  "));

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.id")).isEqualTo("tst_taxi");
        assertThat(r.<String>at("$.title")).as("khoảng trắng hai đầu bị cắt").isEqualTo("Booking a taxi");
        assertThat(r.<String>at("$.setting")).isEqualTo("The learner needs a taxi.");
        assertThat(r.<String>at("$.level")).isEqualTo("A2");
        assertThat(r.<List<String>>at("$.goals")).containsExactly("DAILY", "TRAVEL");
        assertThat(r.<List<String>>at("$.suggestedPhrases")).containsExactly("To the airport, please.", "How much will it cost?", "Please stop here.");
        assertThat(r.<Boolean>at("$.active")).as("mặc định hiện ngay").isTrue();

        assertThat(publicIds(user)).hasSize(37).contains("tst_taxi");
        var found = api.get("/api/ai/scenarios?query=taxi", user.accessToken());
        assertThat(found.<List<String>>at("$[*].id")).containsExactly("tst_taxi");
        assertThat(found.<Boolean>at("$[0].countsForLevel")).as("người dùng mới trình độ B1, kịch bản A2 dễ hơn nên không tính vào tiến độ").isFalse();

        var row = jdbc.queryForMap("select admin_id, detail ->> 'reason' as reason from admin_action_log where action = 'CREATE_SCENARIO'");
        assertThat(((Number) row.get("admin_id")).longValue()).isEqualTo(userId(admin.email()));
        assertThat((String) row.get("reason")).contains("Booking a taxi").contains("A2");
        assertThat(auditCount("CREATE_SCENARIO", "tst_taxi")).isEqualTo(1);
    }

    @Test
    @DisplayName("Mục tiêu viết thường được chuẩn hóa, mục tiêu trùng bị gộp, thứ tự giữ nguyên")
    void goalsAreNormalised() {
        var admin = newAdmin();

        var r = create(admin, with("goals", List.of("travel", "WORK", "Travel")));

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<List<String>>at("$.goals")).containsExactly("TRAVEL", "WORK");
    }

    @Test
    @DisplayName("Thêm với active = false: lưu ở trạng thái ẩn, người dùng chưa thấy")
    void createHidden() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        var r = create(admin, with("active", false));

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<Boolean>at("$.active")).isFalse();
        assertThat(publicIds(user)).doesNotContain("tst_taxi");
        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'CREATE_SCENARIO'", String.class)).contains("để ẩn");
    }

    @Test
    @DisplayName("Trùng mã thì 409 SCENARIO_ID_EXISTS và kịch bản cũ không bị đổi")
    void duplicateId() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);

        var dup = create(admin, with("title", "Another title"));
        assertThat(dup.status()).isEqualTo(409);
        assertThat(dup.code()).isEqualTo("SCENARIO_ID_EXISTS");
        assertThat(jdbc.queryForObject("select title from scenario where id = 'tst_taxi'", String.class)).isEqualTo("Booking a taxi");

        var seed = create(admin, with("id", "ordering_food"));
        assertThat(seed.status()).as("trùng cả với kịch bản có sẵn").isEqualTo(409);
        assertThat(auditCount("CREATE_SCENARIO", "ordering_food")).isZero();
    }

    @Test
    @DisplayName("Thêm sai thì 400 VALIDATION_ERROR và không tạo gì: mã, tên, mức, mục tiêu, mẫu câu, thời lượng, các trường chữ")
    void createValidation() {
        var admin = newAdmin();
        List<Map<String, Object>> bad = new ArrayList<>();
        // mã
        for (String id : List.of("Tst_Upper", "ab", "1tst", "tst-dash", "tst taxi", "tst_" + "a".repeat(37))) {
            bad.add(with("id", id));
        }
        bad.add(with("id", ""));
        // tên
        bad.add(with("title", "   "));
        bad.add(with("title", "T".repeat(81)));
        bad.add(with("title", null));
        // mức
        bad.add(with("level", "D1"));
        bad.add(with("level", ""));
        bad.add(with("level", null));
        // mục tiêu
        bad.add(with("goals", List.of()));
        bad.add(with("goals", List.of("SWIMMING")));
        bad.add(with("goals", null));
        // mẫu câu
        bad.add(with("suggestedPhrases", List.of("a", "b")));
        bad.add(with("suggestedPhrases", List.of("a", "b", "c", "d", "e", "f")));
        bad.add(with("suggestedPhrases", List.of("a", "b", "  ")));
        bad.add(with("suggestedPhrases", List.of("a", "b", "x".repeat(121))));
        bad.add(with("suggestedPhrases", null));
        // thời lượng
        for (String minutes : List.of("5", "abc", "10-5", "0-5", "5-61", "5 - 10", "-5", "5-", "100-200")) {
            bad.add(with("estimatedMinutes", minutes));
        }
        // các trường chữ: rỗng hoặc quá dài
        bad.add(with("role", ""));
        bad.add(with("role", "r".repeat(121)));
        bad.add(with("setting", ""));
        bad.add(with("setting", "s".repeat(1001)));
        bad.add(with("learnerGoal", " "));
        bad.add(with("learnerGoal", "g".repeat(501)));
        bad.add(with("openingLine", ""));
        bad.add(with("openingLine", "o".repeat(501)));

        for (var overrides : bad) {
            var r = create(admin, overrides);
            assertThat(r.status()).as("%s -> %s", overrides, r.body()).isEqualTo(400);
            assertThat(r.code()).as("%s", overrides).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(total()).isEqualTo(36);
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action = 'CREATE_SCENARIO'", Long.class)).isZero();
    }

    @Test
    @DisplayName("Các giá trị đúng ở biên đều nhận: mã 3 và 40 ký tự, tên 80 ký tự, 5 mẫu câu, thời lượng 1-60")
    void createBoundaryValuesAccepted() {
        var admin = newAdmin();

        assertThat(create(admin, with("id", "tst")).status()).isEqualTo(201);
        assertThat(create(admin, with("id", "tst_" + "a".repeat(36))).status()).isEqualTo(201);
        assertThat(create(admin, with("id", "tst_long_title", "title", "T".repeat(80))).status()).isEqualTo(201);
        assertThat(create(admin, with("id", "tst_five", "suggestedPhrases", List.of("a", "b", "c", "d", "e"))).status()).isEqualTo(201);
        assertThat(create(admin, with("id", "tst_minutes", "estimatedMinutes", "1-60")).status()).isEqualTo(201);
    }

    // ------------------------------------------------------------------ sửa

    @Test
    @DisplayName("Sửa từng phần: chỉ trường được gửi đổi, trường khác giữ nguyên; nhật ký chỉ ghi TÊN trường, không ghi nội dung")
    void partialUpdate() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);

        var r = update(admin, "tst_taxi", Json.of("title", "Taking a taxi", "level", "B1", "suggestedPhrases", List.of("One", "Two", "Three")));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.title")).isEqualTo("Taking a taxi");
        assertThat(r.<String>at("$.level")).isEqualTo("B1");
        assertThat(r.<List<String>>at("$.suggestedPhrases")).containsExactly("One", "Two", "Three");
        assertThat(r.<String>at("$.role")).as("trường không gửi giữ nguyên").isEqualTo("a taxi driver");
        assertThat(r.<List<String>>at("$.goals")).containsExactly("DAILY", "TRAVEL");
        String reason = jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'UPDATE_SCENARIO'", String.class);
        assertThat(reason).isEqualTo("Sửa: tên, mức khó, mẫu câu");
        assertThat(reason).doesNotContain("Taking a taxi").doesNotContain("One");
    }

    @Test
    @DisplayName("Sửa có hiệu lực ngay ở app: đổi mức thì countsForLevel đổi, đổi tên thì tìm theo tên mới")
    void updateReflectsInApp() {
        var admin = newAdmin();
        var user = newVerifiedAccount();   // trình độ B1
        assertThat(create(admin, with("level", "A2")).status()).isEqualTo(201);
        String counts = "$[?(@.id=='tst_taxi')].countsForLevel";
        assertThat(api.get("/api/ai/scenarios?query=taxi", user.accessToken()).<List<Boolean>>at(counts)).containsExactly(false);

        assertThat(update(admin, "tst_taxi", Json.of("level", "B2", "title", "Calling a cab")).status()).isEqualTo(200);

        assertThat(api.get("/api/ai/scenarios?query=cab", user.accessToken()).<List<Boolean>>at(counts)).containsExactly(true);
        assertThat(api.get("/api/ai/scenarios?query=taxi", user.accessToken()).<List<String>>at("$[*].id")).contains("tst_taxi");   // "taxi" còn trong bối cảnh
        assertThat(api.get("/api/ai/scenarios?level=B2&query=cab", user.accessToken()).<List<String>>at("$[*].id")).containsExactly("tst_taxi");
    }

    @Test
    @DisplayName("Gửi lại đúng giá trị cũ thì không đổi gì và không ghi nhật ký")
    void unchangedUpdateWritesNothing() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);

        var r = update(admin, "tst_taxi", Json.of("title", "Booking a taxi", "level", "a2", "goals", List.of("DAILY", "TRAVEL"), "active", true));

        assertThat(r.status()).isEqualTo(200);
        assertThat(auditCount("UPDATE_SCENARIO", "tst_taxi")).isZero();
        assertThat(auditCount("HIDE_SCENARIO", "tst_taxi")).isZero();
        assertThat(auditCount("SHOW_SCENARIO", "tst_taxi")).isZero();
    }

    @Test
    @DisplayName("Ẩn rồi hiện lại: người dùng thấy rồi không thấy rồi lại thấy; nhật ký HIDE_SCENARIO và SHOW_SCENARIO; ẩn lần nữa không ghi thêm")
    void hideAndShow() {
        var admin = newAdmin();
        var user = newVerifiedAccount();
        assertThat(create(admin, with()).status()).isEqualTo(201);
        assertThat(publicIds(user)).contains("tst_taxi");

        assertThat(update(admin, "tst_taxi", "{\"active\":false}").<Boolean>at("$.active")).isFalse();
        assertThat(publicIds(user)).doesNotContain("tst_taxi");
        assertThat(api.get("/api/ai/scenarios/recommended", user.accessToken()).<List<String>>at("$[*].id")).doesNotContain("tst_taxi");
        assertThat(auditCount("HIDE_SCENARIO", "tst_taxi")).isEqualTo(1);

        assertThat(update(admin, "tst_taxi", "{\"active\":false}").status()).isEqualTo(200);
        assertThat(auditCount("HIDE_SCENARIO", "tst_taxi")).as("đã ẩn rồi thì không ghi thêm").isEqualTo(1);

        assertThat(update(admin, "tst_taxi", "{\"active\":true}").<Boolean>at("$.active")).isTrue();
        assertThat(publicIds(user)).contains("tst_taxi");
        assertThat(auditCount("SHOW_SCENARIO", "tst_taxi")).isEqualTo(1);
        assertThat(auditCount("UPDATE_SCENARIO", "tst_taxi")).as("ẩn hiện không phải là sửa nội dung").isZero();
    }

    @Test
    @DisplayName("Vừa sửa nội dung vừa ẩn trong một lần: ghi cả UPDATE_SCENARIO và HIDE_SCENARIO")
    void updateAndHideTogether() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);

        assertThat(update(admin, "tst_taxi", Json.of("role", "a polite taxi driver", "active", false)).status()).isEqualTo(200);

        assertThat(auditCount("UPDATE_SCENARIO", "tst_taxi")).isEqualTo(1);
        assertThat(auditCount("HIDE_SCENARIO", "tst_taxi")).isEqualTo(1);
    }

    @Test
    @DisplayName("Sửa sai thì 400 và giữ nguyên dữ liệu cũ; không gửi trường nào cũng 400; mã không có thì 404")
    void updateValidationAndNotFound() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);

        for (String json : List.of(
                "{}",
                "{\"level\":\"Z9\"}",
                "{\"goals\":[]}",
                "{\"goals\":[\"SWIMMING\"]}",
                "{\"title\":\"  \"}",
                "{\"suggestedPhrases\":[\"only one\"]}",
                "{\"estimatedMinutes\":\"10-5\"}",
                "{\"setting\":\"" + "s".repeat(1001) + "\"}")) {
            var r = update(admin, "tst_taxi", json);
            assertThat(r.status()).as(json).isEqualTo(400);
            assertThat(r.code()).as(json).isEqualTo("VALIDATION_ERROR");
        }
        var row = jdbc.queryForMap("select title, level from scenario where id = 'tst_taxi'");
        assertThat(row.get("title")).isEqualTo("Booking a taxi");
        assertThat(row.get("level")).isEqualTo("A2");

        var missing = update(admin, "tst_khong_co", "{\"active\":false}");
        assertThat(missing.status()).isEqualTo(404);
        assertThat(missing.code()).isEqualTo("SCENARIO_NOT_FOUND");
    }

    @Test
    @DisplayName("Không đổi được mã: gửi kèm id mới thì bị bỏ qua, kịch bản vẫn giữ mã cũ")
    void idCannotChange() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);

        var r = update(admin, "tst_taxi", Json.of("id", "tst_other", "title", "New title"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.id")).isEqualTo("tst_taxi");
        assertThat(jdbc.queryForObject("select count(*) from scenario where id = 'tst_other'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Nhật ký admin lọc theo hành động mới và trả đúng loại đối tượng SCENARIO")
    void auditLogFilterAndTargetType() {
        var admin = newAdmin();
        assertThat(create(admin, with()).status()).isEqualTo(201);
        assertThat(update(admin, "tst_taxi", "{\"active\":false}").status()).isEqualTo(200);

        var created = adminGet(admin, "/logs?action=CREATE_SCENARIO");
        assertThat(created.status()).isEqualTo(200);
        assertThat(created.<List<String>>at("$.items[*].targetType")).containsExactly("SCENARIO");
        assertThat(created.<List<String>>at("$.items[*].targetId")).containsExactly("tst_taxi");
        assertThat(adminGet(admin, "/logs?action=HIDE_SCENARIO").<List<String>>at("$.items[*].targetId")).containsExactly("tst_taxi");
        assertThat(adminGet(admin, "/logs?action=NOT_AN_ACTION").status()).isEqualTo(400);
    }
}
