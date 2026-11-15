package com.pairup.admin.topic;

import com.pairup.admin.audit.AdminAuditService;
import com.pairup.admin.topic.dto.AdminTopicListResponse;
import com.pairup.admin.topic.dto.AdminTopicResponse;
import com.pairup.admin.topic.dto.CreateTopicRequest;
import com.pairup.admin.topic.dto.MoveTopicRequest;
import com.pairup.admin.topic.dto.UpdateTopicRequest;
import com.pairup.common.error.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quản lý chủ đề muốn nói ở màn "Luyện với người" (bảng match_topic) cho web admin: xem, thêm, đổi tên, ẩn hoặc hiện lại, đổi thứ tự.
 *
 * Quy tắc:
 * - KHÔNG xóa chủ đề: bộ lọc của người dùng, hàng đợi và các buổi đã ghép đều lưu theo mã, xóa đi sẽ để lại mã mồ côi. Muốn bỏ thì ẨN.
 * - Mã chủ đề không đổi sau khi tạo (chỉ đổi tên).
 * - Mỗi thao tác ghi một dòng nhật ký (AdminAuditService) trong CÙNG giao dịch; không đổi gì thật thì không ghi.
 * Truy vấn thẳng bằng JdbcTemplate: bảng nhỏ và kết quả là các cột rời, không cần entity.
 */
@Service
public class AdminTopicService {

    private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,29}$");
    private static final int MAX_NAME = 60;

    private static final String LIST_SQL = """
            SELECT t.code, t.name, t.sort_order, t.active,
                   (SELECT count(*) FROM user_preference up WHERE t.code = ANY(up.topics)) AS users_count
            FROM match_topic t
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final AdminAuditService audit;

    public AdminTopicService(NamedParameterJdbcTemplate jdbc, AdminAuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public AdminTopicListResponse list() {
        return new AdminTopicListResponse(queryAll());
    }

    /** Thêm chủ đề mới ở CUỐI danh sách, hiện ngay. Trùng mã thì 409 TOPIC_CODE_EXISTS. */
    @Transactional
    public AdminTopicResponse create(long adminId, CreateTopicRequest req) {
        String code = req == null ? null : req.code();
        if (code == null || !CODE.matcher(code).matches()) {
            throw invalid("Mã chủ đề gồm 2 đến 30 ký tự: chữ IN HOA, số, dấu gạch dưới, bắt đầu bằng chữ cái");
        }
        String name = cleanName(req.name());
        try {
            jdbc.update("INSERT INTO match_topic (code, name, sort_order) "
                            + "VALUES (:code, :name, (SELECT COALESCE(MAX(sort_order), 0) + 1 FROM match_topic))",
                    new MapSqlParameterSource("code", code).addValue("name", name));
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "TOPIC_CODE_EXISTS", "Mã chủ đề này đã có");
        }
        audit.record(adminId, AdminAuditService.CREATE_TOPIC, "TOPIC", code, "Thêm chủ đề \"" + name + "\"");
        return queryOne(code);
    }

    /** Đổi tên, ẩn/hiện. Gửi trường nào đổi trường đó; không có gì khác giá trị cũ thì không làm gì (và không ghi nhật ký). */
    @Transactional
    public AdminTopicResponse update(long adminId, String code, UpdateTopicRequest req) {
        if (req == null || (req.name() == null && req.active() == null)) {
            throw invalid("Phải gửi ít nhất một trường: name hoặc active");
        }
        // khóa dòng để hai admin sửa cùng lúc không đè nhau
        List<String[]> rows = jdbc.query("SELECT name, active FROM match_topic WHERE code = :code FOR UPDATE",
                new MapSqlParameterSource("code", code),
                (rs, i) -> new String[]{rs.getString("name"), String.valueOf(rs.getBoolean("active"))});
        if (rows.isEmpty()) {
            throw notFound();
        }
        String oldName = rows.get(0)[0];
        boolean oldActive = Boolean.parseBoolean(rows.get(0)[1]);

        String name = req.name() == null ? oldName : cleanName(req.name());
        boolean active = req.active() == null ? oldActive : req.active();

        boolean renamed = !name.equals(oldName);
        if (renamed || active != oldActive) {
            jdbc.update("UPDATE match_topic SET name = :name, active = :active, updated_at = now() WHERE code = :code",
                    new MapSqlParameterSource("name", name).addValue("active", active).addValue("code", code));
        }
        if (renamed) {
            audit.record(adminId, AdminAuditService.UPDATE_TOPIC, "TOPIC", code, "Tên: \"" + oldName + "\" -> \"" + name + "\"");
        }
        if (active != oldActive) {
            audit.record(adminId, active ? AdminAuditService.SHOW_TOPIC : AdminAuditService.HIDE_TOPIC, "TOPIC", code, null);
        }
        return queryOne(code);
    }

    /**
     * Dời chủ đề lên hoặc xuống một vị trí (đổi chỗ với chủ đề liền kề, kể cả chủ đề đã ẩn). Ở đầu mà dời lên, hoặc ở cuối mà dời xuống thì không làm gì.
     * Cả danh sách được khóa và đánh số lại 1..n trong một giao dịch, nên không bao giờ có hai chủ đề trùng thứ tự. Trả lại cả danh sách mới.
     */
    @Transactional
    public AdminTopicListResponse move(long adminId, String code, MoveTopicRequest req) {
        String direction = req == null ? null : req.direction();
        if (!"UP".equals(direction) && !"DOWN".equals(direction)) {
            throw invalid("direction phải là UP hoặc DOWN");
        }
        List<String> codes = new ArrayList<>(jdbc.queryForList("SELECT code FROM match_topic ORDER BY sort_order, code FOR UPDATE",
                new MapSqlParameterSource(), String.class));
        int index = codes.indexOf(code);
        if (index < 0) {
            throw notFound();
        }
        int target = "UP".equals(direction) ? index - 1 : index + 1;
        if (target >= 0 && target < codes.size()) {
            String neighbour = codes.get(target);
            codes.set(index, neighbour);
            codes.set(target, code);
            for (int i = 0; i < codes.size(); i++) {
                jdbc.update("UPDATE match_topic SET sort_order = :order, updated_at = now() WHERE code = :code AND sort_order <> :order",
                        new MapSqlParameterSource("order", i + 1).addValue("code", codes.get(i)));
            }
            audit.record(adminId, AdminAuditService.MOVE_TOPIC, "TOPIC", code, ("UP".equals(direction) ? "Lên" : "Xuống") + " một vị trí, đổi chỗ với " + neighbour);
        }
        return new AdminTopicListResponse(queryAll());
    }

    // ------------------------------------------------------------------ nội bộ

    private List<AdminTopicResponse> queryAll() {
        return jdbc.query(LIST_SQL + " ORDER BY t.sort_order, t.code", new MapSqlParameterSource(), (rs, i) -> toResponse(rs));
    }

    private AdminTopicResponse queryOne(String code) {
        return jdbc.query(LIST_SQL + " WHERE t.code = :code", new MapSqlParameterSource("code", code), (rs, i) -> toResponse(rs)).get(0);
    }

    private static AdminTopicResponse toResponse(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AdminTopicResponse(rs.getString("code"), rs.getString("name"), rs.getInt("sort_order"),
                rs.getBoolean("active"), rs.getLong("users_count"));
    }

    private static String cleanName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw invalid("Tên chủ đề từ 1 đến " + MAX_NAME + " ký tự");
        }
        return name;
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TOPIC_NOT_FOUND", "Không có chủ đề này");
    }
}
