package com.pairup.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Danh mục chủ đề luyện với gia sư AI: GET /api/ai/scenarios/recommended và GET /api/ai/scenarios (bảng scenario nạp bằng V18).
 * Bảng scenario KHÔNG bị dọn giữa các test (chỉ bảng người dùng bị dọn), nên test nào sửa dữ liệu phải trả lại trong finally.
 */
class ScenarioTest extends IntegrationTest {

    // ------------------------------------------------------------------ hàm hỗ trợ

    /** Tài khoản đã đăng nhập với trình độ và mục tiêu cho trước (ghi thẳng vào hồ sơ, vì đăng ký chỉ nhận một số trình độ). */
    private Account learner(String level, String... goals) {
        Account a = newVerifiedAccount();
        jdbc.update("update users set level = ?, goals = string_to_array(?, ',') where email = ?", level, String.join(",", goals), a.email());
        return a;
    }

    private List<String> ids(Account a, String path) {
        var r = api.get(path, a.accessToken());
        assertThat(r.status()).as("GET %s: %s", path, r.body()).isEqualTo(200);
        return r.at("$[*].id");
    }

    private List<String> levels(Account a, String path) {
        return api.get(path, a.accessToken()).at("$[*].level");
    }

    // ------------------------------------------------------------------ dữ liệu nạp sẵn

    @Test
    @DisplayName("Dữ liệu nạp sẵn: 36 chủ đề đang hiện, đúng số lượng từng mức, mỗi mục tiêu có ít nhất 5 chủ đề")
    void seedCoversEveryLevelAndGoal() {
        assertThat(jdbc.queryForObject("select count(*) from scenario where active", Integer.class)).isEqualTo(36);
        var perLevel = java.util.Map.of("A1", 3, "A2", 10, "B1", 11, "B2", 5, "C1", 5, "C2", 2);
        perLevel.forEach((level, expected) ->
                assertThat(jdbc.queryForObject("select count(*) from scenario where level = ?", Integer.class, level)).as("mức " + level).isEqualTo(expected));
        for (String goal : List.of("DAILY", "TRAVEL", "WORK", "EXAM", "FUN")) {
            assertThat(jdbc.queryForObject("select count(*) from scenario where ? = any(goals)", Integer.class, goal)).as("mục tiêu " + goal).isGreaterThanOrEqualTo(5);
        }
    }

    @Test
    @DisplayName("Mười chủ đề kiểu TOEIC thêm sau khi đối chiếu nguồn có mặt đúng mức, và du lịch đã có chủ đề ở C1")
    void toeicStyleScenariosAndTravelGap() {
        var expected = java.util.Map.ofEntries(
                java.util.Map.entry("booking_a_table_by_phone", "A2"), java.util.Map.entry("asking_about_an_event_schedule", "A2"),
                java.util.Map.entry("welcoming_a_visitor_to_the_office", "A2"), java.util.Map.entry("buying_medicine_at_a_pharmacy", "A2"),
                java.util.Map.entry("rescheduling_a_meeting", "B1"), java.util.Map.entry("changing_a_business_trip", "B1"),
                java.util.Map.entry("opening_a_bank_account", "B1"), java.util.Map.entry("exam_express_opinion", "B1"),
                java.util.Map.entry("delay_and_proposing_a_solution", "B2"), java.util.Map.entry("cancelled_flight_complaint", "C1"));
        expected.forEach((id, level) ->
                assertThat(jdbc.queryForObject("select level from scenario where id = ?", String.class, id)).as(id).isEqualTo(level));
        // lỗ hổng cũ: người trình độ cao có mục tiêu du lịch không có chủ đề nào đúng mục tiêu
        assertThat(jdbc.queryForObject("select count(*) from scenario where level >= 'C1' and 'TRAVEL' = any(goals)", Integer.class)).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("Kể chuyện du lịch là B1 (CEFR xếp kể trải nghiệm và sự kiện ở B1), không còn nằm ở B2; ba chủ đề luyện thi đã đổi tên nhưng giữ mã")
    void adjustmentsAfterSourceCheck() {
        Account a = learner("A1");
        assertThat(ids(a, "/api/ai/scenarios?level=B1")).contains("sharing_travel_stories");
        assertThat(ids(a, "/api/ai/scenarios?level=B2")).doesNotContain("sharing_travel_stories");
        assertThat(jdbc.queryForObject("select title from scenario where id = 'exam_speaking_part_1'", String.class)).isEqualTo("Exam practice: answering questions");
        assertThat(jdbc.queryForObject("select title from scenario where id = 'exam_speaking_part_2'", String.class)).isEqualTo("Exam practice: a one-minute talk");
        assertThat(jdbc.queryForObject("select title from scenario where id = 'exam_speaking_part_3'", String.class)).isEqualTo("Exam practice: discussing ideas");
    }

    @Test
    @DisplayName("Dữ liệu nạp sẵn: chủ đề nào cũng có đủ các biến của lời dặn và câu mở đầu không rỗng")
    void seedRowsAreComplete() {
        int bad = jdbc.queryForObject("""
                select count(*) from scenario
                where length(btrim(role)) = 0 or length(btrim(setting)) = 0 or length(btrim(learner_goal)) = 0
                   or length(btrim(opening_line)) = 0 or estimated_minutes !~ '^[0-9]+-[0-9]+$'
                """, Integer.class);
        assertThat(bad).isZero();
    }

    @Test
    @DisplayName("Ràng buộc bảng: mục tiêu lạ, mức lạ, mã sai dạng và số mẫu câu ngoài 3 đến 5 đều bị từ chối")
    void tableConstraints() {
        String insert = "insert into scenario (id, title, level, goals, role, setting, learner_goal, opening_line, suggested_phrases, estimated_minutes) "
                + "values (?, 't', ?, string_to_array(?, ','), 'r', 's', 'g', 'o', ?::jsonb, '3-5')";
        String ok = "[\"a\", \"b\", \"c\"]";
        assertThatThrownBy(() -> jdbc.update(insert, "bad_goal", "A1", "DAILY,SWIMMING", ok)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "no_goal", "A1", "", ok)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "bad_level", "D1", "DAILY", ok)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "Bad-Id", "A1", "DAILY", ok)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "two_phrases", "A1", "DAILY", "[\"a\", \"b\"]")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "six_phrases", "A1", "DAILY", "[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, "not_array", "A1", "DAILY", "{\"a\": 1}")).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("select count(*) from scenario", Integer.class)).isEqualTo(36);
    }

    // ------------------------------------------------------------------ xác thực và hình dạng phản hồi

    @Test
    @DisplayName("Chưa đăng nhập thì 401 ở cả hai API")
    void requiresAuth() {
        assertThat(api.get("/api/ai/scenarios/recommended").status()).isEqualTo(401);
        assertThat(api.get("/api/ai/scenarios").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Mỗi chủ đề trả đủ id, tên, mức, mục tiêu, bối cảnh, việc cần làm, thời lượng, countsForLevel; KHÔNG lộ vai AI, câu mở đầu, mẫu câu")
    void responseShape() {
        Account a = learner("A2", "TRAVEL");
        var r = api.get("/api/ai/scenarios?query=airport", a.accessToken());
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$[0].id")).isEqualTo("airport_check_in");
        assertThat(r.<String>at("$[0].title")).isEqualTo("Checking in at the airport");
        assertThat(r.<String>at("$[0].level")).isEqualTo("B1");
        assertThat(r.<List<String>>at("$[0].goals")).containsExactly("TRAVEL");
        assertThat(r.<String>at("$[0].setting")).isNotBlank();
        assertThat(r.<String>at("$[0].learnerGoal")).isNotBlank();
        assertThat(r.<String>at("$[0].estimatedMinutes")).isEqualTo("5-10");
        assertThat(r.<Boolean>at("$[0].countsForLevel")).isTrue();
        assertThat(r.body()).doesNotContain("role").doesNotContain("openingLine").doesNotContain("suggestedPhrases").doesNotContain("active");
    }

    // ------------------------------------------------------------------ gợi ý

    @Test
    @DisplayName("Gợi ý: chỉ chủ đề ngang hoặc khó hơn trình độ, tối đa 10, và tất cả đều tính vào tiến độ")
    void recommendedOnlyEqualOrHarder() {
        Account a = learner("B1", "TRAVEL");
        var r = api.get("/api/ai/scenarios/recommended", a.accessToken());
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<String>>at("$[*].level")).hasSizeLessThanOrEqualTo(10).isNotEmpty().allMatch(l -> l.compareTo("B1") >= 0);
        assertThat(r.<List<Boolean>>at("$[*].countsForLevel")).allMatch(b -> b);
    }

    @Test
    @DisplayName("Gợi ý: chủ đề khớp mục tiêu xếp trước, trong nhóm đó chủ đề sát trình độ xếp trước")
    void recommendedGoalMatchesFirst() {
        Account a = learner("B1", "EXAM");
        List<String> ids = ids(a, "/api/ai/scenarios/recommended");
        // bảy chủ đề có mục tiêu EXAM từ B1 trở lên, theo mức tăng dần; cùng mức thì theo tên (ví dụ ở C1: Debating... đứng trước Exam practice...)
        assertThat(ids.subList(0, 7)).containsExactly("exam_speaking_part_1", "exam_express_opinion", "exam_speaking_part_2",
                "delay_and_proposing_a_solution", "debating_social_media", "exam_speaking_part_3", "discussing_current_affairs");
        // các chủ đề không khớp mục tiêu vẫn có mặt phía sau (mục tiêu chỉ quyết định thứ tự)
        assertThat(ids).hasSize(10);
    }

    @Test
    @DisplayName("Gợi ý: khớp nhiều mục tiêu hơn thì xếp trước")
    void recommendedMoreGoalsFirst() {
        Account a = learner("B1", "FUN", "EXAM");
        List<String> ids = ids(a, "/api/ai/scenarios/recommended");
        // ba chủ đề khớp cả hai mục tiêu (C1, C1, C2) đứng trước chủ đề chỉ khớp một mục tiêu ở mức thấp hơn
        assertThat(ids.subList(0, 3)).containsExactly("debating_social_media", "exam_speaking_part_3", "discussing_current_affairs");
    }

    @Test
    @DisplayName("Gợi ý: người chưa chọn mục tiêu vẫn có danh sách, xếp theo mức từ sát trình độ trở lên")
    void recommendedWithoutGoals() {
        Account a = learner("B1");
        List<String> levels = levels(a, "/api/ai/scenarios/recommended");
        assertThat(levels).hasSize(10).isSorted();
        assertThat(levels.get(0)).isEqualTo("B1");
    }

    @Test
    @DisplayName("Gợi ý: trình độ C2 chỉ nhận chủ đề C2")
    void recommendedForTopLevel() {
        Account a = learner("C2", "WORK");
        assertThat(levels(a, "/api/ai/scenarios/recommended")).isNotEmpty().allMatch("C2"::equals);
    }

    @Test
    @DisplayName("Gợi ý đọc trình độ từ hồ sơ tại lúc gọi: hồ sơ đổi thì danh sách đổi")
    void recommendedFollowsProfile() {
        Account a = learner("C1", "DAILY");
        assertThat(levels(a, "/api/ai/scenarios/recommended")).allMatch(l -> l.compareTo("C1") >= 0);
        jdbc.update("update users set level = 'A1' where email = ?", a.email());
        assertThat(levels(a, "/api/ai/scenarios/recommended")).contains("A1");
    }

    @Test
    @DisplayName("Chủ đề bị ẩn không hiện ở gợi ý lẫn tìm kiếm")
    void hiddenScenarioIsNotListed() {
        Account a = learner("B2", "WORK");
        assertThat(ids(a, "/api/ai/scenarios?query=interview")).contains("job_interview");
        try {
            jdbc.update("update scenario set active = false where id = 'job_interview'");
            assertThat(ids(a, "/api/ai/scenarios?query=interview")).doesNotContain("job_interview");
            assertThat(ids(a, "/api/ai/scenarios/recommended")).doesNotContain("job_interview");
            assertThat(ids(a, "/api/ai/scenarios")).hasSize(35);
        } finally {
            jdbc.update("update scenario set active = true where id = 'job_interview'");
        }
    }

    // ------------------------------------------------------------------ tìm kiếm

    @Test
    @DisplayName("Không gửi tham số: liệt kê cả 36 chủ đề, xếp theo mức")
    void searchWithoutParamsListsAll() {
        Account a = learner("B1", "DAILY");
        List<String> levels = levels(a, "/api/ai/scenarios");
        assertThat(levels).hasSize(36).isSorted();
        assertThat(levels.get(0)).isEqualTo("A1");
    }

    @Test
    @DisplayName("Từ khóa: không phân biệt hoa thường, tìm trong tên và cả trong bối cảnh")
    void searchByKeyword() {
        Account a = learner("B1");
        assertThat(ids(a, "/api/ai/scenarios?query=airport")).containsExactly("airport_check_in");
        assertThat(ids(a, "/api/ai/scenarios?query=AIRPORT")).containsExactly("airport_check_in");
        // "refund" chỉ nằm trong phần bối cảnh của chủ đề trả hàng, không có trong tên
        assertThat(ids(a, "/api/ai/scenarios?query=refund")).contains("returning_a_faulty_product");
        assertThat(ids(a, "/api/ai/scenarios?query=khong-co-chu-de-nay")).isEmpty();
    }

    @Test
    @DisplayName("Từ khóa chứa % hoặc _ được coi là chữ thường, không khớp mọi chủ đề")
    void wildcardsAreLiteral() {
        Account a = learner("B1");
        assertThat(ids(a, "/api/ai/scenarios?query=%25")).isEmpty();
        assertThat(ids(a, "/api/ai/scenarios?query=_")).isEmpty();
        assertThat(ids(a, "/api/ai/scenarios?query=a%25b")).isEmpty();
    }

    @Test
    @DisplayName("Từ khóa toàn khoảng trắng coi như không có từ khóa")
    void blankQueryIsIgnored() {
        Account a = learner("B1");
        assertThat(ids(a, "/api/ai/scenarios?query=%20%20")).hasSize(36);
    }

    @Test
    @DisplayName("Chọn mức khó: chỉ trả đúng mức đó, nhận cả chữ thường")
    void searchByLevel() {
        Account a = learner("B1");
        assertThat(levels(a, "/api/ai/scenarios?level=B2")).hasSize(5).allMatch("B2"::equals);
        assertThat(levels(a, "/api/ai/scenarios?level=b2")).hasSize(5);
        assertThat(ids(a, "/api/ai/scenarios?level=C2")).containsExactlyInAnyOrder("negotiating_a_contract", "discussing_current_affairs");
    }

    @Test
    @DisplayName("Mức DỄ hơn trình độ vẫn tìm được nhưng countsForLevel = false; mức bằng hoặc cao hơn thì true")
    void easierLevelDoesNotCount() {
        Account a = learner("B1");
        var easier = api.get("/api/ai/scenarios?level=A2", a.accessToken());
        assertThat(easier.<List<Object>>at("$")).hasSize(10);
        assertThat(easier.<List<Boolean>>at("$[*].countsForLevel")).allMatch(b -> !b);
        assertThat(api.get("/api/ai/scenarios?level=B1", a.accessToken()).<List<Boolean>>at("$[*].countsForLevel")).allMatch(b -> b);
        assertThat(api.get("/api/ai/scenarios?level=C1", a.accessToken()).<List<Boolean>>at("$[*].countsForLevel")).allMatch(b -> b);
    }

    @Test
    @DisplayName("Từ khóa và mức khó dùng cùng lúc: phải thỏa cả hai")
    void keywordAndLevelCombined() {
        Account a = learner("B1");
        assertThat(ids(a, "/api/ai/scenarios?query=interview&level=B2")).containsExactly("job_interview");
        assertThat(ids(a, "/api/ai/scenarios?query=interview&level=A1")).isEmpty();
    }

    @Test
    @DisplayName("Tham số sai: mức không phải A1 đến C2 hoặc từ khóa quá 80 ký tự thì 400 VALIDATION_ERROR")
    void searchValidation() {
        Account a = learner("B1");
        var badLevel = api.get("/api/ai/scenarios?level=Z9", a.accessToken());
        assertThat(badLevel.status()).isEqualTo(400);
        assertThat(badLevel.code()).isEqualTo("VALIDATION_ERROR");

        var tooLong = api.get("/api/ai/scenarios?query=" + "a".repeat(81), a.accessToken());
        assertThat(tooLong.status()).isEqualTo(400);
        assertThat(tooLong.code()).isEqualTo("VALIDATION_ERROR");

        assertThat(api.get("/api/ai/scenarios?query=" + "a".repeat(80), a.accessToken()).status()).isEqualTo(200);
    }
}
