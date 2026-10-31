-- Ghép cặp, bước B: trạng thái mic/camera trong phòng gọi, và báo cáo người dùng.
-- LƯU Ý: không sửa file này sau khi đã chạy (Flyway kiểm tra mã checksum). Muốn đổi thì tạo file V13__...

-- Mic/camera của hai người trong phòng gọi (a = user_a_id, b = user_b_id của buổi ghép). NULL = người đó chưa báo lần nào (chưa biết).
-- App báo qua PUT /api/match/sessions/{id}/status; người kia nhận sự kiện PEER_MEDIA, và hỏi lại được bằng GET /api/match/current.
ALTER TABLE call_session
    ADD COLUMN a_mic BOOLEAN,
    ADD COLUMN a_cam BOOLEAN,
    ADD COLUMN b_mic BOOLEAN,
    ADD COLUMN b_cam BOOLEAN;

-- Báo cáo người dùng (từ màn kết thúc buổi hoặc từ khung chat). Admin xử lý ở Module 7; điểm AI (ai_*) điền ở Module 8, hiện luôn là NONE.
-- Một báo cáo nhắm vào MỘT trong hai: một phòng gọi (call_session_id) hoặc một cuộc trò chuyện (conversation_id).
CREATE TABLE report (
    id              BIGSERIAL    PRIMARY KEY,
    reporter_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reported_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    call_session_id UUID         REFERENCES call_session (id) ON DELETE CASCADE,
    conversation_id BIGINT       REFERENCES conversation (id) ON DELETE CASCADE,
    reason          VARCHAR(15)  NOT NULL,                       -- INSULT, HARASSMENT, SPAM, OTHER
    description     VARCHAR(500),
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',     -- PENDING, RESOLVED, IGNORED
    ai_status       VARCHAR(10)  NOT NULL DEFAULT 'NONE',        -- NONE, PENDING, DONE, FAILED
    ai_label        VARCHAR(15),
    ai_score        NUMERIC(4,3),
    ai_reason       TEXT,
    handled_by      BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    handled_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_report_one_target CHECK ((call_session_id IS NULL) <> (conversation_id IS NULL)),
    CONSTRAINT ck_report_reason CHECK (reason IN ('INSULT', 'HARASSMENT', 'SPAM', 'OTHER')),
    CONSTRAINT ck_report_status CHECK (status IN ('PENDING', 'RESOLVED', 'IGNORED')),
    CONSTRAINT ck_report_not_self CHECK (reporter_id <> reported_id)
);

-- Mỗi người báo cáo một phòng gọi một lần, và một cuộc trò chuyện một lần (chống bấm lặp lại và chống dùng báo cáo để quấy rối người khác)
CREATE UNIQUE INDEX uq_report_reporter_session ON report (reporter_id, call_session_id) WHERE call_session_id IS NOT NULL;
CREATE UNIQUE INDEX uq_report_reporter_conversation ON report (reporter_id, conversation_id) WHERE conversation_id IS NOT NULL;
-- Hàng chờ của admin: báo cáo đang chờ, cũ trước
CREATE INDEX idx_report_status_created ON report (status, created_at);
-- Đếm số người KHÁC NHAU đã báo cáo cùng một người
CREATE INDEX idx_report_reported ON report (reported_id);
