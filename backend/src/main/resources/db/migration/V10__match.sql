-- Luyện với người: ghép cặp ngẫu nhiên (đặc tả Module 2). Hàng đợi, buổi ghép, bộ lọc ghép của người dùng.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V11__...

-- Bộ lọc ghép của người dùng (nằm cùng bảng cài đặt): ghép với người cùng bậc / thấp hơn / cao hơn (bậc = nhóm A, B, C), và chủ đề muốn nói.
-- Mặc định: chỉ ghép cùng bậc, không giới hạn chủ đề (mảng rỗng = "chủ đề nào cũng được").
ALTER TABLE user_preference
    ADD COLUMN match_same   BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN match_lower  BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN match_higher BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN topics       TEXT[]  NOT NULL DEFAULT '{}',
    ADD CONSTRAINT ck_user_preference_match_scope CHECK (match_same OR match_lower OR match_higher);

-- HÀNG ĐỢI: mỗi người đang "Tìm bạn luyện" có đúng một dòng; xóa dòng khi ghép xong hoặc hủy tìm.
-- Bộ lọc được CHỤP lại lúc vào hàng đợi (đổi bộ lọc sau đó chỉ có hiệu lực từ lượt tìm sau), kể cả trình độ.
CREATE TABLE match_queue (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      BIGINT      NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    level_group  SMALLINT    NOT NULL,                       -- 1 = A (A1, A2), 2 = B (B1, B2), 3 = C (C1, C2)
    match_same   BOOLEAN     NOT NULL,
    match_lower  BOOLEAN     NOT NULL,
    match_higher BOOLEAN     NOT NULL,
    topics       TEXT[]      NOT NULL DEFAULT '{}',
    enqueued_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_match_queue_group CHECK (level_group BETWEEN 1 AND 3)
);

-- Duyệt người chờ lâu nhất trước
CREATE INDEX idx_match_queue_enqueued ON match_queue (enqueued_at);

-- BUỔI GHÉP: một buổi luyện giữa hai người lạ. ACTIVE = đang nói chuyện, ENDED = đã kết thúc.
CREATE TABLE match_session (
    id         UUID        PRIMARY KEY,
    user_a_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    user_b_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    pair_key   VARCHAR(41) NOT NULL,                          -- "nhỏ:lớn" theo mã người dùng: tìm "hai người này đã ghép chưa" nhanh
    topic      VARCHAR(30),                                   -- chủ đề trùng của hai người, rỗng nếu không có
    status     VARCHAR(10) NOT NULL,
    end_reason VARCHAR(15),                                   -- END (một bên kết thúc), NEXT (một bên bấm Next), DISCONNECT (rớt mạng), BANNED
    rating_a   SMALLINT,                                      -- đánh giá của mỗi bên: -1 hoặc 1 (làm ở bước sau)
    rating_b   SMALLINT,
    started_at TIMESTAMPTZ NOT NULL,
    ended_at   TIMESTAMPTZ,
    CONSTRAINT ck_match_session_status CHECK (status IN ('ACTIVE', 'ENDED')),
    CONSTRAINT ck_match_session_distinct CHECK (user_a_id <> user_b_id)
);

CREATE INDEX idx_match_session_pair ON match_session (pair_key);
-- "Người này đang trong buổi nào" (hỏi rất thường xuyên): chỉ lập chỉ mục các buổi đang diễn ra, theo từng bên
CREATE INDEX idx_match_session_active_a ON match_session (user_a_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_match_session_active_b ON match_session (user_b_id) WHERE status = 'ACTIVE';

-- Phòng gọi trên SDK dùng chung cho gọi bạn (V9) và ghép ngẫu nhiên: mỗi phòng thuộc đúng MỘT trong hai nguồn.
ALTER TABLE call_session
    ALTER COLUMN direct_call_id DROP NOT NULL,
    ADD COLUMN match_session_id UUID UNIQUE REFERENCES match_session (id) ON DELETE CASCADE,
    ADD CONSTRAINT ck_call_session_one_source CHECK ((direct_call_id IS NULL) <> (match_session_id IS NULL));
