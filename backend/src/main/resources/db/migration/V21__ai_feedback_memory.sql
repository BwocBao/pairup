-- Nhận xét sau buổi luyện (ai_feedback) và bộ nhớ gia sư (ai_memory), theo đặc tả mục dữ liệu "Gia sư AI".
-- Hai bảng này chưa có chức năng ghi: worker chấm điểm làm ở bước công thức điểm, bộ nhớ làm sau đó. Tạo ngay để cùng một đợt với vòng đời buổi luyện.
CREATE TABLE ai_feedback (
    session_id          UUID PRIMARY KEY REFERENCES ai_session (id) ON DELETE CASCADE,
    status              VARCHAR(12) NOT NULL,                       -- OK | INSUFFICIENT | FAILED
    score_total         SMALLINT,
    score_grammar       SMALLINT,
    score_vocab         SMALLINT,
    score_fluency       SMALLINT,
    score_pronunciation SMALLINT,                                   -- các cột điểm null khi không đủ dữ liệu
    wpm                 REAL,
    word_count          INT,
    error_count         INT,
    label               VARCHAR(20),
    details             JSONB,                                      -- new_words, strengths, recurring_errors, suggestion
    score_version       VARCHAR(10),
    prompt_version      VARCHAR(20),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ai_feedback_status CHECK (status IN ('OK', 'INSUFFICIENT', 'FAILED')),
    CONSTRAINT ck_ai_feedback_scores CHECK (
        (score_total IS NULL OR score_total BETWEEN 0 AND 100)
        AND (score_grammar IS NULL OR score_grammar BETWEEN 0 AND 100)
        AND (score_vocab IS NULL OR score_vocab BETWEEN 0 AND 100)
        AND (score_fluency IS NULL OR score_fluency BETWEEN 0 AND 100)
        AND (score_pronunciation IS NULL OR score_pronunciation BETWEEN 0 AND 100))
);

CREATE TABLE ai_memory (
    user_id         BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    summary         TEXT,
    frequent_errors JSONB,
    vocab_to_review JSONB,
    interests       JSONB,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- "Mỗi người một buổi AI đang chạy" phải đúng cả khi code có lỗi: chỉ mục DUY NHẤT một phần thay cho chỉ mục thường ở V20.
-- Việc kiểm tra thật nằm ở AiSessionService (giữ khóa người dùng rồi kiểm tra); chỉ mục này là lưới an toàn cuối cùng.
DROP INDEX ix_ai_session_active;
CREATE UNIQUE INDEX ux_ai_session_active ON ai_session (user_id) WHERE status = 'ACTIVE';
