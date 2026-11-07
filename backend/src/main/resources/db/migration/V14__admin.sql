-- Nền cho trang quản trị (web admin): lần đăng nhập gần nhất, thông tin thiết bị của phiên, nhật ký thao tác của admin.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V15__...

-- Lần đăng nhập thành công gần nhất (mở phiên mới: đăng nhập, xác nhận email, đổi mật khẩu). null = chưa đăng nhập lần nào.
ALTER TABLE users ADD COLUMN last_login_at TIMESTAMPTZ;

-- Thông tin của phiên (lúc đăng nhập): User-Agent rút gọn và địa chỉ IP. Chỉ admin xem được. IP lưu dạng chữ (IPv6 dài nhất 45 ký tự)
-- thay vì kiểu INET để không phải khai báo kiểu riêng cho Hibernate.
ALTER TABLE refresh_token
    ADD COLUMN device_info VARCHAR(255),
    ADD COLUMN ip          VARCHAR(45);

-- Nhật ký mọi thao tác của admin (khóa, mở khóa, xử lý báo cáo...). Chỉ thêm dòng, không sửa hay xóa.
-- target_type: USER, REPORT...; target_id để dạng chữ vì mã đích có thể là số hoặc UUID. detail: {"reason": "..."} khi admin nhập lý do.
CREATE TABLE admin_action_log (
    id          BIGSERIAL    PRIMARY KEY,
    admin_id    BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    action      VARCHAR(30)  NOT NULL,
    target_type VARCHAR(20),
    target_id   VARCHAR(40),
    detail      JSONB,
    ip          VARCHAR(45),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_admin_action_log_created ON admin_action_log (created_at DESC);
CREATE INDEX idx_admin_action_log_target ON admin_action_log (target_type, target_id, id DESC);
