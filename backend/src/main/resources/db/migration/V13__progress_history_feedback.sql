-- Nhóm "Tiến bộ và lịch sử": mốc và lịch sử đổi trình độ, góp ý của người dùng, chỉ mục cho lịch sử buổi ghép cặp.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V14__...

-- Mốc lần đổi trình độ gần nhất: "tiến độ lên trình độ" tính số phút và chuỗi ngày kể từ mốc này (lúc đăng ký thì bằng created_at).
ALTER TABLE users ADD COLUMN level_changed_at TIMESTAMPTZ;
UPDATE users SET level_changed_at = created_at;
ALTER TABLE users
    ALTER COLUMN level_changed_at SET NOT NULL,
    ALTER COLUMN level_changed_at SET DEFAULT now();

-- Hành trình trình độ (A2 -> B1 -> B2 kèm ngày). Người dùng không tự đổi trình độ được: dòng INITIAL ghi lúc đăng ký, dòng AUTO ghi khi
-- hệ thống tự nâng (làm cùng gia sư AI). Người dùng đã có từ trước được tạo một dòng INITIAL theo trình độ hiện tại.
CREATE TABLE level_history (
    id          BIGSERIAL   PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    from_level  VARCHAR(2),                                  -- null ở dòng INITIAL
    to_level    VARCHAR(2)  NOT NULL,
    reason      VARCHAR(8)  NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_level_history_reason CHECK (reason IN ('INITIAL', 'AUTO'))
);
INSERT INTO level_history (user_id, from_level, to_level, reason, created_at)
SELECT id, NULL, level, 'INITIAL', created_at FROM users;
CREATE INDEX idx_level_history_user ON level_history (user_id, id);

-- Màn "Gửi góp ý" và "Báo lỗi". areas: các khu vực lỗi người dùng chọn (màn cho chọn nhiều), rating: số sao hài lòng (màn Góp ý).
CREATE TABLE app_feedback (
    id             BIGSERIAL     PRIMARY KEY,
    user_id        BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type           VARCHAR(10)   NOT NULL,
    areas          TEXT[]        NOT NULL DEFAULT '{}',      -- LOGIN, MATCHING, AI_TUTOR, CALL, NOTIFICATION
    rating         SMALLINT,
    content        VARCHAR(2000) NOT NULL,
    screenshot_url VARCHAR(255),                             -- chưa có API tải ảnh lên, để dành
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_app_feedback_type CHECK (type IN ('SUGGESTION', 'BUG')),
    CONSTRAINT ck_app_feedback_rating CHECK (rating IS NULL OR rating BETWEEN 1 AND 5)
);
CREATE INDEX idx_app_feedback_created ON app_feedback (created_at DESC);

-- Lịch sử buổi ghép cặp của một người: các buổi đã kết thúc, mới nhất trước (chỉ mục cũ chỉ có phần ACTIVE).
CREATE INDEX idx_match_session_user_a_started ON match_session (user_a_id, started_at DESC);
CREATE INDEX idx_match_session_user_b_started ON match_session (user_b_id, started_at DESC);
