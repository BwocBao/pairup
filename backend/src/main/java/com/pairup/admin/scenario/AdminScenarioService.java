package com.pairup.admin.scenario;

import com.pairup.admin.audit.AdminAuditService;
import com.pairup.admin.scenario.dto.AdminScenarioListResponse;
import com.pairup.admin.scenario.dto.AdminScenarioResponse;
import com.pairup.admin.scenario.dto.CreateScenarioRequest;
import com.pairup.admin.scenario.dto.UpdateScenarioRequest;
import com.pairup.common.error.ApiException;
import com.pairup.user.service.ProfileRules;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin quản lý kịch bản luyện với gia sư AI (bảng {@code scenario}): xem, thêm, sửa, ẩn hoặc hiện lại. Nội dung do admin TỰ VIẾT; việc LLM soạn nháp để admin duyệt
 * sẽ thêm sau khi nối LLM thật.
 *
 * Quy tắc:
 * - KHÔNG xóa kịch bản: các buổi luyện (sau này) tham chiếu theo mã, xóa đi sẽ để lại mã mồ côi. Muốn bỏ thì ẨN.
 * - Mã kịch bản không đổi sau khi tạo; các trường còn lại sửa được.
 * - Kiểm tra dữ liệu ở đây TRƯỚC khi ghi (báo lỗi rõ cho admin), ràng buộc CHECK của bảng chỉ là lớp bảo vệ thứ hai.
 * - Mỗi thao tác ghi một dòng nhật ký (AdminAuditService) trong CÙNG giao dịch; không đổi gì thật thì không ghi. Nhật ký chỉ ghi TÊN các trường đã sửa, không ghi nội dung.
 * Truy vấn thẳng bằng JdbcTemplate (các cột mảng và JSON đọc, ghi ngay trong SQL nên không cần thư viện JSON).
 */
@Service
public class AdminScenarioService {

    private static final Pattern ID = Pattern.compile("^[a-z][a-z0-9_]{2,39}$");
    private static final Pattern MINUTES = Pattern.compile("^(\\d{1,2})-(\\d{1,2})$");
    private static final Set<String> LEVELS = Set.of("A1", "A2", "B1", "B2", "C1", "C2");

    private static final int MAX_TITLE = 80;
    private static final int MAX_ROLE = 120;
    private static final int MAX_SETTING = 1000;
    private static final int MAX_LEARNER_GOAL = 500;
    private static final int MAX_OPENING = 500;
    private static final int MAX_PHRASE = 120;
    private static final int MAX_MINUTES = 60;

    // cột mảng text[] đọc thẳng; mẫu câu là JSONB nên đổi thành text[] theo đúng thứ tự phần tử
    private static final String SELECT_SQL = """
            SELECT id, title, level, goals, role, setting, learner_goal, opening_line,
                   ARRAY(SELECT e FROM jsonb_array_elements_text(suggested_phrases) WITH ORDINALITY AS t(e, n) ORDER BY n) AS phrases,
                   estimated_minutes, active
            FROM scenario
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final AdminAuditService audit;

    public AdminScenarioService(NamedParameterJdbcTemplate jdbc, AdminAuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Các trường nội dung của một kịch bản (chưa gồm mã và trạng thái ẩn). */
    private record Fields(String title, String level, List<String> goals, String role, String setting, String learnerGoal,
                          String openingLine, List<String> phrases, String minutes) {
    }

    @Transactional(readOnly = true)
    public AdminScenarioListResponse list() {
        return new AdminScenarioListResponse(jdbc.query(SELECT_SQL + " ORDER BY level, title, id", new MapSqlParameterSource(), (rs, i) -> toResponse(rs)));
    }

    /** Thêm kịch bản mới, hiện ngay (trừ khi gửi {@code active = false}). Trùng mã thì 409 SCENARIO_ID_EXISTS. */
    @Transactional
    public AdminScenarioResponse create(long adminId, CreateScenarioRequest req) {
        if (req == null) {
            throw invalid("Thiếu nội dung kịch bản");
        }
        String id = req.id() == null ? null : req.id().trim();
        if (id == null || !ID.matcher(id).matches()) {
            throw invalid("Mã kịch bản gồm 3 đến 40 ký tự: chữ thường, số, dấu gạch dưới, bắt đầu bằng chữ cái");
        }
        Fields f = clean(new Fields(req.title(), req.level(), req.goals(), req.role(), req.setting(), req.learnerGoal(),
                req.openingLine(), req.suggestedPhrases(), req.estimatedMinutes()));
        boolean active = req.active() == null || req.active();
        try {
            jdbc.update("""
                    INSERT INTO scenario (id, title, level, goals, role, setting, learner_goal, opening_line, suggested_phrases, estimated_minutes, active)
                    VALUES (:id, :title, :level, CAST(:goals AS text[]), :role, :setting, :learnerGoal, :openingLine,
                            to_jsonb(CAST(:phrases AS text[])), :minutes, :active)
                    """, params(f).addValue("id", id).addValue("active", active));
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "SCENARIO_ID_EXISTS", "Mã kịch bản này đã có");
        }
        audit.record(adminId, AdminAuditService.CREATE_SCENARIO, "SCENARIO", id, "Thêm kịch bản \"" + f.title() + "\" (" + f.level() + ")" + (active ? "" : ", để ẩn"));
        return queryOne(id);
    }

    /**
     * Sửa nội dung, ẩn hoặc hiện lại. Gửi trường nào đổi trường đó; không có gì khác giá trị cũ thì không làm gì (và không ghi nhật ký).
     * Nội dung sau khi gộp vẫn phải hợp lệ như lúc thêm.
     */
    @Transactional
    public AdminScenarioResponse update(long adminId, String id, UpdateScenarioRequest req) {
        if (req == null || (req.title() == null && req.level() == null && req.goals() == null && req.role() == null && req.setting() == null
                && req.learnerGoal() == null && req.openingLine() == null && req.suggestedPhrases() == null && req.estimatedMinutes() == null
                && req.active() == null)) {
            throw invalid("Phải gửi ít nhất một trường cần sửa");
        }
        // khóa dòng để hai admin sửa cùng lúc không đè nhau
        List<AdminScenarioResponse> rows = jdbc.query(SELECT_SQL + " WHERE id = :id FOR UPDATE", new MapSqlParameterSource("id", id), (rs, i) -> toResponse(rs));
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SCENARIO_NOT_FOUND", "Không có kịch bản này");
        }
        AdminScenarioResponse old = rows.get(0);
        Fields before = new Fields(old.title(), old.level(), old.goals(), old.role(), old.setting(), old.learnerGoal(), old.openingLine(),
                old.suggestedPhrases(), old.estimatedMinutes());
        Fields after = clean(new Fields(
                req.title() == null ? before.title() : req.title(),
                req.level() == null ? before.level() : req.level(),
                req.goals() == null ? before.goals() : req.goals(),
                req.role() == null ? before.role() : req.role(),
                req.setting() == null ? before.setting() : req.setting(),
                req.learnerGoal() == null ? before.learnerGoal() : req.learnerGoal(),
                req.openingLine() == null ? before.openingLine() : req.openingLine(),
                req.suggestedPhrases() == null ? before.phrases() : req.suggestedPhrases(),
                req.estimatedMinutes() == null ? before.minutes() : req.estimatedMinutes()));
        boolean active = req.active() == null ? old.active() : req.active();

        List<String> changed = changedFields(before, after);
        if (!changed.isEmpty() || active != old.active()) {
            jdbc.update("""
                    UPDATE scenario SET title = :title, level = :level, goals = CAST(:goals AS text[]), role = :role, setting = :setting,
                           learner_goal = :learnerGoal, opening_line = :openingLine, suggested_phrases = to_jsonb(CAST(:phrases AS text[])),
                           estimated_minutes = :minutes, active = :active
                    WHERE id = :id
                    """, params(after).addValue("id", id).addValue("active", active));
        }
        if (!changed.isEmpty()) {
            audit.record(adminId, AdminAuditService.UPDATE_SCENARIO, "SCENARIO", id, "Sửa: " + String.join(", ", changed));
        }
        if (active != old.active()) {
            audit.record(adminId, active ? AdminAuditService.SHOW_SCENARIO : AdminAuditService.HIDE_SCENARIO, "SCENARIO", id, null);
        }
        return queryOne(id);
    }

    // ------------------------------------------------------------------ kiểm tra dữ liệu

    /** Cắt khoảng trắng và kiểm tra từng trường; trả bản đã làm sạch. Sai thì 400 VALIDATION_ERROR kèm câu nói rõ trường nào. */
    private static Fields clean(Fields f) {
        String title = text(f.title(), "Tên kịch bản", MAX_TITLE);
        String level = f.level() == null ? "" : f.level().trim().toUpperCase();
        if (!LEVELS.contains(level)) {
            throw invalid("Mức khó chỉ nhận A1, A2, B1, B2, C1 hoặc C2");
        }
        return new Fields(title, level, goals(f.goals()), text(f.role(), "Vai AI", MAX_ROLE), text(f.setting(), "Bối cảnh", MAX_SETTING),
                text(f.learnerGoal(), "Việc người học cần làm", MAX_LEARNER_GOAL), text(f.openingLine(), "Câu mở đầu", MAX_OPENING),
                phrases(f.phrases()), minutes(f.minutes()));
    }

    private static String text(String raw, String name, int max) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.length() > max) {
            throw invalid(name + " từ 1 đến " + max + " ký tự");
        }
        return value;
    }

    /** 1 đến 5 mục tiêu khác nhau, mỗi mục nằm trong bộ giá trị của hồ sơ người dùng ({@link ProfileRules#GOALS}); giữ thứ tự, bỏ trùng. */
    private static List<String> goals(List<String> raw) {
        Set<String> result = new LinkedHashSet<>();
        if (raw != null) {
            for (String g : raw) {
                String value = g == null ? "" : g.trim().toUpperCase();
                if (!ProfileRules.GOALS.contains(value)) {
                    throw invalid("Mục tiêu chỉ nhận: " + ProfileRules.GOALS);
                }
                result.add(value);
            }
        }
        if (result.isEmpty()) {
            throw invalid("Phải có ít nhất một mục tiêu");
        }
        return new ArrayList<>(result);
    }

    private static List<String> phrases(List<String> raw) {
        List<String> result = new ArrayList<>();
        if (raw != null) {
            for (String p : raw) {
                result.add(text(p, "Mỗi mẫu câu", MAX_PHRASE));
            }
        }
        if (result.size() < 3 || result.size() > 5) {
            throw invalid("Cần từ 3 đến 5 mẫu câu gợi ý");
        }
        return result;
    }

    private static String minutes(String raw) {
        String value = raw == null ? "" : raw.trim();
        Matcher m = MINUTES.matcher(value);
        if (m.matches()) {
            int low = Integer.parseInt(m.group(1));
            int high = Integer.parseInt(m.group(2));
            if (low >= 1 && low <= high && high <= MAX_MINUTES) {
                return value;
            }
        }
        throw invalid("Thời lượng dạng \"thấp-cao\" phút, ví dụ 5-10 (thấp không lớn hơn cao, tối đa " + MAX_MINUTES + ")");
    }

    // ------------------------------------------------------------------ nội bộ

    private static List<String> changedFields(Fields a, Fields b) {
        List<String> names = new ArrayList<>();
        if (!a.title().equals(b.title())) {
            names.add("tên");
        }
        if (!a.level().equals(b.level())) {
            names.add("mức khó");
        }
        if (!a.goals().equals(b.goals())) {
            names.add("mục tiêu");
        }
        if (!a.role().equals(b.role())) {
            names.add("vai AI");
        }
        if (!a.setting().equals(b.setting())) {
            names.add("bối cảnh");
        }
        if (!a.learnerGoal().equals(b.learnerGoal())) {
            names.add("việc cần làm");
        }
        if (!a.openingLine().equals(b.openingLine())) {
            names.add("câu mở đầu");
        }
        if (!a.phrases().equals(b.phrases())) {
            names.add("mẫu câu");
        }
        if (!a.minutes().equals(b.minutes())) {
            names.add("thời lượng");
        }
        return names;
    }

    private static MapSqlParameterSource params(Fields f) {
        return new MapSqlParameterSource()
                .addValue("title", f.title())
                .addValue("level", f.level())
                .addValue("goals", f.goals().toArray(new String[0]))
                .addValue("role", f.role())
                .addValue("setting", f.setting())
                .addValue("learnerGoal", f.learnerGoal())
                .addValue("openingLine", f.openingLine())
                .addValue("phrases", f.phrases().toArray(new String[0]))
                .addValue("minutes", f.minutes());
    }

    private AdminScenarioResponse queryOne(String id) {
        return jdbc.query(SELECT_SQL + " WHERE id = :id", new MapSqlParameterSource("id", id), (rs, i) -> toResponse(rs)).get(0);
    }

    private static AdminScenarioResponse toResponse(ResultSet rs) throws SQLException {
        return new AdminScenarioResponse(rs.getString("id"), rs.getString("title"), rs.getString("level"), textArray(rs, "goals"),
                rs.getString("role"), rs.getString("setting"), rs.getString("learner_goal"), rs.getString("opening_line"),
                textArray(rs, "phrases"), rs.getString("estimated_minutes"), rs.getBoolean("active"));
    }

    private static List<String> textArray(ResultSet rs, String column) throws SQLException {
        Array array = rs.getArray(column);
        return array == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList((String[]) array.getArray()));
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
