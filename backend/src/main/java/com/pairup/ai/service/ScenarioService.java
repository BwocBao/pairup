package com.pairup.ai.service;

import com.pairup.ai.dto.ScenarioResponse;
import com.pairup.common.error.ApiException;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Danh mục chủ đề luyện với gia sư AI (bảng {@code scenario}, nạp bằng Flyway; xem V18). Chỉ ĐỌC: hai việc là gợi ý theo hồ sơ và tìm kiếm.
 *
 * Về mức khó: A1 &lt; A2 &lt; B1 &lt; B2 &lt; C1 &lt; C2 trùng đúng thứ tự chữ cái nên so sánh chuỗi là so sánh mức
 * (cột {@code level} có CHECK chỉ nhận sáu giá trị này). Chủ đề "tính vào tiến độ lên trình độ" khi mức của nó BẰNG HOẶC CAO HƠN trình độ người học
 * (đặc tả Module 4); chủ đề dễ hơn vẫn luyện được, chỉ không được tính.
 */
@Service
public class ScenarioService {

    /** Số chủ đề tối đa ở danh sách gợi ý. */
    static final int RECOMMENDED_LIMIT = 10;
    /** Số kết quả tối đa của tìm kiếm (danh mục chỉ vài chục dòng nên chưa cần phân trang). */
    static final int SEARCH_LIMIT = 50;
    /** Độ dài tối đa của từ khóa tìm kiếm. */
    static final int QUERY_MAX_LENGTH = 80;
    static final Set<String> LEVELS = Set.of("A1", "A2", "B1", "B2", "C1", "C2");

    private static final String COLUMNS = "id, title, level, goals, setting, learner_goal, estimated_minutes";

    private final NamedParameterJdbcTemplate jdbc;

    public ScenarioService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Hồ sơ rút gọn của người dùng, đủ để gợi ý. */
    private record Learner(String level, List<String> goals) {
    }

    /**
     * Gợi ý cho {@code userId}: chỉ chủ đề NGANG HOẶC KHÓ HƠN trình độ hiện tại, khớp mục tiêu trong hồ sơ xếp trước (khớp nhiều mục tiêu hơn xếp trước),
     * rồi chủ đề sát trình độ hơn xếp trước. Mục tiêu chỉ quyết định THỨ TỰ chứ không loại chủ đề, để người chưa chọn mục tiêu, hoặc có mục tiêu mà
     * ít chủ đề khớp, vẫn có danh sách thay vì màn trống. Server đọc trình độ và mục tiêu từ hồ sơ, không nhận qua tham số (không giả được).
     */
    public List<ScenarioResponse> recommended(Long userId) {
        Learner me = learner(userId);
        // đếm số mục tiêu của chủ đề trùng với mục tiêu của người dùng, không phân biệt thứ tự
        String sql = "SELECT " + COLUMNS + " FROM scenario WHERE active AND level >= :level "
                + "ORDER BY (SELECT count(*) FROM unnest(goals) AS g WHERE g = ANY (:goals)) DESC, level, title "
                + "LIMIT " + RECOMMENDED_LIMIT;
        var params = new MapSqlParameterSource()
                .addValue("level", me.level())
                .addValue("goals", me.goals().toArray(new String[0]));
        return jdbc.query(sql, params, (rs, i) -> toResponse(rs, me.level()));
    }

    /**
     * Tìm chủ đề theo từ khóa (tên, bối cảnh, việc cần làm) và/hoặc mức khó, kể cả mức DỄ hơn trình độ. Cả hai tham số đều tùy chọn;
     * không có gì thì liệt kê tất cả. Sắp theo mức rồi theo tên.
     */
    public List<ScenarioResponse> search(Long userId, String query, String level) {
        String q = query == null ? "" : query.trim();
        if (q.length() > QUERY_MAX_LENGTH) {
            throw badRequest("Từ khóa tìm kiếm tối đa " + QUERY_MAX_LENGTH + " ký tự");
        }
        String wantedLevel = level == null || level.isBlank() ? null : level.trim().toUpperCase();
        if (wantedLevel != null && !LEVELS.contains(wantedLevel)) {
            throw badRequest("Mức khó chỉ nhận A1, A2, B1, B2, C1 hoặc C2");
        }
        Learner me = learner(userId);

        // dựng câu lệnh theo điều kiện thay vì "(:x IS NULL OR ...)": PostgreSQL không đoán được kiểu của tham số null trong biểu thức đó
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM scenario WHERE active");
        var params = new MapSqlParameterSource();
        if (wantedLevel != null) {
            sql.append(" AND level = :level");
            params.addValue("level", wantedLevel);
        }
        if (!q.isEmpty()) {
            sql.append(" AND (title ILIKE :pattern OR setting ILIKE :pattern OR learner_goal ILIKE :pattern)");
            params.addValue("pattern", "%" + escapeLike(q) + "%");
        }
        sql.append(" ORDER BY level, title LIMIT ").append(SEARCH_LIMIT);
        return jdbc.query(sql.toString(), params, (rs, i) -> toResponse(rs, me.level()));
    }

    /** Coi %, _ và \ trong từ khóa là chữ thường, không phải ký tự đại diện của LIKE (nếu không, gõ "%" sẽ khớp mọi chủ đề). */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private Learner learner(Long userId) {
        List<Learner> rows = jdbc.query("SELECT level, goals FROM users WHERE id = :id", new MapSqlParameterSource("id", userId),
                (rs, i) -> new Learner(rs.getString("level"), textArray(rs, "goals")));
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Tài khoản không tồn tại");
        }
        return rows.get(0);
    }

    private static ScenarioResponse toResponse(ResultSet rs, String userLevel) throws SQLException {
        String level = rs.getString("level");
        return new ScenarioResponse(rs.getString("id"), rs.getString("title"), level, textArray(rs, "goals"),
                rs.getString("setting"), rs.getString("learner_goal"), rs.getString("estimated_minutes"),
                level.compareTo(userLevel) >= 0);
    }

    private static List<String> textArray(ResultSet rs, String column) throws SQLException {
        Array array = rs.getArray(column);
        if (array == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Arrays.asList((String[]) array.getArray()));
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
