-- Cuộc gọi video cho bạn bè (đặc tả: direct_call, call_session, device_token).
-- Giai đoạn này chỉ có gọi 1-1 giữa hai người đã là bạn. Cuộc gọi ghép ngẫu nhiên (match_session) làm sau: lúc đó migration mới sẽ thêm
-- cột match_session_id vào call_session và nới ràng buộc direct_call_id.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V10__...

-- Một lời mời gọi từ caller tới callee trong một cuộc trò chuyện. Vòng đời:
--   RINGING -> ACCEPTED -> ENDED         (nhận rồi kết thúc)
--   RINGING -> REJECTED | CANCELLED | EXPIRED   (người nhận từ chối | người gọi hủy | hết 60 giây)
--   (tạo thẳng) BUSY                      (người nhận đang ở cuộc gọi khác)
CREATE TABLE direct_call (
    id              UUID         PRIMARY KEY,
    conversation_id BIGINT       NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    caller_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    callee_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status          VARCHAR(10)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    expires_at      TIMESTAMPTZ  NOT NULL,        -- hết hạn đổ chuông: created_at + 60 giây
    accepted_at     TIMESTAMPTZ,                  -- bắt đầu tính phút luyện từ lúc này
    ended_at        TIMESTAMPTZ,
    CHECK (status IN ('RINGING', 'ACCEPTED', 'REJECTED', 'EXPIRED', 'CANCELLED', 'BUSY', 'ENDED')),
    CHECK (caller_id <> callee_id)
);

-- Mỗi cặp chỉ có MỘT cuộc gọi đang hoạt động (đổ chuông hoặc đang gọi). Lưới an toàn cuối cùng: code đã khóa người dùng trước khi chèn.
CREATE UNIQUE INDEX uq_direct_call_active ON direct_call (conversation_id) WHERE status IN ('RINGING', 'ACCEPTED');
-- Hỏi "người này đang bận không" (đang có cuộc gọi hoạt động ở bất kỳ cuộc trò chuyện nào), theo từng vai
CREATE INDEX idx_direct_call_caller_active ON direct_call (caller_id) WHERE status IN ('RINGING', 'ACCEPTED');
CREATE INDEX idx_direct_call_callee_active ON direct_call (callee_id) WHERE status IN ('RINGING', 'ACCEPTED');
-- Tiến trình quét: tìm cuộc đổ chuông đã quá hạn, và cuộc đang gọi quá lâu (bị kẹt vì một máy sập)
CREATE INDEX idx_direct_call_ringing_expiry ON direct_call (expires_at) WHERE status = 'RINGING';
CREATE INDEX idx_direct_call_accepted_since ON direct_call (accepted_at) WHERE status = 'ACCEPTED';

-- Phòng gọi trên SDK (Agora) của một cuộc gọi đã được nhận. Hình và tiếng đi thẳng giữa hai máy qua SDK, server chỉ ký token vào phòng này.
CREATE TABLE call_session (
    id               UUID         PRIMARY KEY,
    kind             VARCHAR(10)  NOT NULL DEFAULT 'DIRECT',   -- DIRECT (gọi cho bạn); sau này thêm RANDOM (ghép ngẫu nhiên)
    direct_call_id   UUID         NOT NULL UNIQUE REFERENCES direct_call (id) ON DELETE CASCADE,
    sdk_channel      VARCHAR(64)  NOT NULL UNIQUE,             -- tên phòng trên SDK
    started_at       TIMESTAMPTZ  NOT NULL,
    ended_at         TIMESTAMPTZ,
    duration_seconds INT
);

-- Mã thiết bị để gửi thông báo đẩy FCM (một người nhiều máy; một mã chỉ thuộc một người: đổi tài khoản trên máy thì mã chuyển sang người mới).
CREATE TABLE device_token (
    id         BIGSERIAL    PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    fcm_token  VARCHAR(255) NOT NULL UNIQUE,
    platform   VARCHAR(10)  NOT NULL DEFAULT 'ANDROID',
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_device_token_user ON device_token (user_id, updated_at DESC);
