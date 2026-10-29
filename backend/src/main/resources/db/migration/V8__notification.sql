-- Bảng thông báo (theo đặc tả, mục "notification"). Giai đoạn này chỉ có chức năng KẾT BẠN GHI vào bảng (lời mời, đồng ý, từ chối);
-- API đọc danh sách và đánh dấu đã đọc, cùng các loại MESSAGE, MISSED_CALL, LEVEL_UP, SYSTEM sẽ làm ở chức năng Thông báo sau.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V9__...

CREATE TABLE notification (
    id              BIGSERIAL    PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,        -- NGƯỜI NHẬN thông báo
    type            VARCHAR(20)  NOT NULL,        -- FRIEND_REQUEST, FRIEND_ACCEPTED, FRIEND_DECLINED (sau này: MESSAGE, MISSED_CALL, LEVEL_UP, SYSTEM)
    actor_id        BIGINT       REFERENCES users (id) ON DELETE SET NULL,                -- người gây ra thông báo (người gửi lời mời...)
    conversation_id BIGINT       REFERENCES conversation (id) ON DELETE CASCADE,
    payload         JSONB,                        -- dữ liệu phụ của từng loại (chưa dùng ở kết bạn)
    resolved_at     TIMESTAMPTZ,                  -- đã xử lý (lời mời đã được trả lời hoặc đã thành bạn): app ẩn nút Chấp nhận/Từ chối
    read_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Danh sách thông báo của một người, mới nhất trước
CREATE INDEX idx_notification_user_created ON notification (user_id, created_at DESC);
-- Đếm số chưa đọc nhanh: chỉ lập chỉ mục các dòng chưa đọc
CREATE INDEX idx_notification_user_unread ON notification (user_id) WHERE read_at IS NULL;
-- Tìm các lời mời kết bạn còn chờ của một cuộc trò chuyện để đóng lại khi hai người thành bạn hoặc bị từ chối
CREATE INDEX idx_notification_friend_pending ON notification (conversation_id) WHERE type = 'FRIEND_REQUEST' AND resolved_at IS NULL;
