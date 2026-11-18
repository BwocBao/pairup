-- Nhật ký từng lượt gọi mô hình của gợi ý (hint.v1) và bộ nhớ gia sư (memory.v1), để trang "Gia sư AI" của admin có số đo (độ trễ, lỗi, JSON hỏng)
-- cho hai việc này như đã có cho lời đáp, kiểm lỗi và nhận xét (các việc đó ghi số đo ngay trong ai_turn và ai_feedback).
-- KHÔNG ghi người dùng, buổi hay nội dung nào: chỉ số đo. Tự xóa dòng cũ (pairup.ai.call-log-retention, mặc định 90 ngày).
CREATE TABLE ai_call_log (
    id             BIGSERIAL PRIMARY KEY,
    kind           VARCHAR(10) NOT NULL,                  -- HINT | MEMORY
    outcome        VARCHAR(10) NOT NULL,                  -- OK | INVALID (AI trả sai định dạng) | ERROR (mô hình lỗi, hết hạn mức, quá hạn) | LIMIT (gợi ý: hết lượt dùng AI của buổi, không gọi mô hình)
    provider       VARCHAR(10),
    model_name     VARCHAR(60),
    prompt_version VARCHAR(20),
    latency_ms     INT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ai_call_log_kind CHECK (kind IN ('HINT', 'MEMORY')),
    CONSTRAINT ck_ai_call_log_outcome CHECK (outcome IN ('OK', 'INVALID', 'ERROR', 'LIMIT'))
);
CREATE INDEX ix_ai_call_log_created ON ai_call_log (created_at);
