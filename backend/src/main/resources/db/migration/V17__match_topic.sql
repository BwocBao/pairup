-- DANH SÁCH CHỦ ĐỀ muốn nói ở màn "Luyện với người", chuyển từ mã nguồn vào cơ sở dữ liệu để admin thêm, sửa, ẩn và sắp xếp ngay trên web admin
-- (không cần sửa code và triển khai lại), app Android đọc danh sách từ GET /api/topics.
--
-- code      : mã chủ đề, KHÓA và KHÔNG đổi sau khi tạo, vì bộ lọc người dùng (user_preference.topics), hàng đợi (match_queue.topics) và buổi ghép
--             (match_session.topic) đều lưu theo mã. Chữ in hoa, số và dấu gạch dưới, bắt đầu bằng chữ cái.
-- name      : tên hiển thị tiếng Việt (admin sửa được).
-- sort_order: thứ tự hiển thị, nhỏ trước. Admin đổi bằng nút lên/xuống (backend đánh số lại 1..n).
-- active    : false = ẨN: không hiện ở app và không chọn thêm được; KHÔNG xóa vì người dùng đã chọn rồi vẫn còn mã trong bộ lọc, và các buổi cũ vẫn ghi mã này.
CREATE TABLE match_topic (
    code        VARCHAR(30)  PRIMARY KEY,
    name        VARCHAR(60)  NOT NULL,
    sort_order  INT          NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_match_topic_code CHECK (code ~ '^[A-Z][A-Z0-9_]{1,29}$'),
    CONSTRAINT ck_match_topic_name CHECK (length(btrim(name)) > 0)
);

-- 10 chủ đề đã có sẵn từ trước (mã giữ nguyên để dữ liệu cũ vẫn đúng). Sáu chủ đề đầu theo thứ tự trên màn thiết kế.
INSERT INTO match_topic (code, name, sort_order) VALUES
    ('TECH',   'Công nghệ', 1),
    ('WORK',   'Công việc', 2),
    ('TRAVEL', 'Du lịch',   3),
    ('MUSIC',  'Âm nhạc',   4),
    ('MOVIES', 'Phim ảnh',  5),
    ('FOOD',   'Ẩm thực',   6),
    ('SPORTS', 'Thể thao',  7),
    ('STUDY',  'Học tập',   8),
    ('HEALTH', 'Sức khỏe',  9),
    ('GAMES',  'Trò chơi',  10);
