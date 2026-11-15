package com.pairup.match.service;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Đọc danh sách chủ đề muốn nói từ bảng {@code match_topic} (admin thêm, sửa, ẩn trên web admin; xem AdminTopicService).
 * Chủ đề ĐÃ ẨN không hiện ở app và không chọn thêm được, nhưng người dùng đã chọn từ trước vẫn giữ mã trong bộ lọc (vô hại, không ai sửa lại).
 * Không đệm trong bộ nhớ: mỗi lần chỉ là một truy vấn nhỏ trên bảng vài chục dòng, đổi lại admin sửa là có hiệu lực ngay trên mọi máy chủ.
 */
@Service
public class MatchTopicService {

    /** Một chủ đề để hiển thị. */
    public record Topic(String code, String name) {
    }

    private final JdbcTemplate jdbc;

    public MatchTopicService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Các chủ đề đang hiện, theo thứ tự hiển thị. */
    public List<Topic> listActive() {
        return jdbc.query("SELECT code, name FROM match_topic WHERE active ORDER BY sort_order, code",
                (rs, i) -> new Topic(rs.getString("code"), rs.getString("name")));
    }

    /** Mã này là chủ đề đang hiện (có và chưa ẩn) không. */
    public boolean isActive(String code) {
        if (code == null) {
            return false;
        }
        Boolean found = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM match_topic WHERE code = ? AND active)", Boolean.class, code);
        return Boolean.TRUE.equals(found);
    }
}
