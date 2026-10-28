-- Tin nhắn riêng giữa hai người: cuộc trò chuyện, tin nhắn, danh sách chặn. Thiết kế theo đặc tả (Module 5).

-- Mỗi cặp hai người có ĐÚNG MỘT cuộc trò chuyện. user_a_id luôn nhỏ hơn user_b_id để cặp (3,7) và (7,3) là một.
CREATE TABLE conversation (
    id              BIGSERIAL PRIMARY KEY,
    user_a_id       BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,   -- xóa user thì xóa cuộc trò chuyện
    user_b_id       BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    pair_key        VARCHAR(41) NOT NULL,                       -- "a:b" (a < b), khóa duy nhất cho cặp, dùng để chống tạo trùng
    -- Chuẩn bị sẵn cho chức năng kết bạn (làm sau): hiện luôn là NONE
    friend_status   VARCHAR(10) NOT NULL DEFAULT 'NONE',        -- NONE | REQUESTED | FRIENDS
    requested_by    BIGINT      REFERENCES users (id) ON DELETE SET NULL,  -- người gửi lời mời đang chờ
    friends_since   TIMESTAMPTZ,
    last_message_at TIMESTAMPTZ,                                -- để sắp danh sách theo tin mới nhất
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_conversation_pair UNIQUE (pair_key),
    CONSTRAINT ck_conversation_order CHECK (user_a_id < user_b_id),
    CONSTRAINT ck_conversation_friend_status CHECK (friend_status IN ('NONE', 'REQUESTED', 'FRIENDS'))
);

CREATE INDEX idx_conversation_user_a ON conversation (user_a_id);
CREATE INDEX idx_conversation_user_b ON conversation (user_b_id);

CREATE TABLE direct_message (
    id              BIGSERIAL PRIMARY KEY,                      -- tăng dần, dùng làm mốc "lấy các tin sau tin số N" khi nối lại
    conversation_id BIGINT       NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    sender_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    content         VARCHAR(1000) NOT NULL,
    client_msg_id   VARCHAR(40)  NOT NULL,                      -- mã do app tự đặt cho mỗi tin; gửi lại cùng mã không tạo tin thứ hai
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    read_at         TIMESTAMPTZ,                                -- lúc NGƯỜI NHẬN đọc; rỗng = chưa đọc
    CONSTRAINT uq_direct_message_client UNIQUE (sender_id, client_msg_id)
);

-- Tải lịch sử theo trang (mới nhất trước) và lấy bù tin sau một mốc
CREATE INDEX idx_direct_message_conversation ON direct_message (conversation_id, id DESC);
-- Đếm tin chưa đọc nhanh: chỉ lập chỉ mục các dòng chưa đọc
CREATE INDEX idx_direct_message_unread ON direct_message (conversation_id) WHERE read_at IS NULL;

CREATE TABLE blocked_user (
    blocker_id BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,   -- người chặn
    blocked_id BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,   -- người bị chặn
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT ck_blocked_user_not_self CHECK (blocker_id <> blocked_id)
);

-- Kiểm tra chặn hai chiều: "ai đang chặn tôi" cần tìm theo blocked_id
CREATE INDEX idx_blocked_user_blocked ON blocked_user (blocked_id);
