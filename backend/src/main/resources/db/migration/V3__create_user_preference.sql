-- Chức năng 5: cài đặt của người dùng (nhắc luyện tập, giọng gia sư AI, quyền riêng tư, thông báo).
-- Mỗi người đúng MỘT dòng (khóa chính chính là user_id). Dòng được tạo khi người dùng mở cài đặt lần đầu
-- (xem SettingsService), nên người chưa từng mở cài đặt không có dòng và dùng các giá trị mặc định bên dưới.
-- Bộ lọc ghép cặp (cùng bậc/thấp hơn/cao hơn, chủ đề) sẽ được thêm cột bằng một migration riêng ở giai đoạn ghép cặp.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V4__...

CREATE TABLE user_preference (
    user_id              BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,   -- xóa user thì xóa luôn cài đặt

    -- Nhắc luyện tập
    reminder_enabled     BOOLEAN       NOT NULL DEFAULT FALSE,
    reminder_time        TIME,                                    -- giờ nhắc, ví dụ 20:00 (rỗng nếu chưa đặt)
    reminder_days        INTEGER       NOT NULL DEFAULT 127,      -- 7 ngày dạng bit (bit0=T2 ... bit6=CN); 127 = mọi ngày

    -- Giọng gia sư AI
    ai_speed             NUMERIC(3, 2) NOT NULL DEFAULT 1.00,     -- tốc độ nói: chỉ 0.75, 1.00 hoặc 1.25
    ai_show_subtitle     BOOLEAN       NOT NULL DEFAULT TRUE,     -- hiện chữ tiếng Anh khi AI nói
    ai_show_translation  BOOLEAN       NOT NULL DEFAULT FALSE,    -- hiện bản dịch tiếng Việt

    -- Quyền riêng tư và thông báo
    show_online          BOOLEAN       NOT NULL DEFAULT TRUE,     -- bạn bè thấy mình đang online
    allow_invites        BOOLEAN       NOT NULL DEFAULT TRUE,     -- cho phép nhận lời mời luyện lại
    ai_memory_enabled    BOOLEAN       NOT NULL DEFAULT TRUE,     -- cho gia sư AI nhớ lỗi/từ vựng buổi trước
    push_enabled         BOOLEAN       NOT NULL DEFAULT TRUE,     -- nhận thông báo đẩy khi không mở app

    -- Chốt chặn cuối ở tầng CSDL: dù code có sót kiểm tra, giá trị sai vẫn không lưu được
    CONSTRAINT ck_pref_ai_speed CHECK (ai_speed IN (0.75, 1.00, 1.25)),
    CONSTRAINT ck_pref_reminder_days CHECK (reminder_days BETWEEN 0 AND 127)
);
