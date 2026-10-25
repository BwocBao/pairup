-- Chức năng 6: xác nhận email lúc đăng ký và quên mật khẩu (dùng chung bảng email_code).
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V5__...

-- Đã nhập đúng mã xác nhận gửi qua email chưa. Chưa xác nhận thì không đăng nhập được.
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

-- Tài khoản đã có TRƯỚC migration này được coi là đã xác nhận, để không bị khóa ngoài. Tài khoản tạo SAU đó
-- nhận giá trị mặc định FALSE ở trên.
UPDATE users SET email_verified = TRUE;

-- Mã 6 số cho hai mục đích: VERIFY_EMAIL (xác nhận email) và RESET_PASSWORD (quên mật khẩu).
CREATE TABLE email_code (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,  -- xóa user thì xóa mã
    purpose                 VARCHAR(20) NOT NULL,
    code_hash               CHAR(64)    NOT NULL,        -- HMAC-SHA256(khóa bí mật của server, mã). KHÔNG lưu mã gốc
    attempts                INTEGER     NOT NULL DEFAULT 0,   -- số lần nhập sai (tối đa 5)
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at              TIMESTAMPTZ NOT NULL,        -- mã hết hạn lúc này (10 phút sau khi tạo)
    used_at                 TIMESTAMPTZ,                 -- đã dùng thành công, hoặc bị hủy do nhập sai quá nhiều
    reset_token_hash        CHAR(64),                    -- chỉ RESET_PASSWORD: SHA-256 của resetToken cấp sau khi nhập đúng mã
    reset_token_expires_at  TIMESTAMPTZ,
    CONSTRAINT ck_email_code_purpose CHECK (purpose IN ('VERIFY_EMAIL', 'RESET_PASSWORD'))
);

-- Tìm mã mới nhất của một người theo mục đích
CREATE INDEX idx_email_code_user ON email_code (user_id, purpose, created_at DESC);

-- Tra resetToken nhanh và không cho hai dòng trùng token
CREATE UNIQUE INDEX uq_email_code_reset_token ON email_code (reset_token_hash) WHERE reset_token_hash IS NOT NULL;
