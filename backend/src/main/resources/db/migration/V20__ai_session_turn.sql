-- Buổi luyện với gia sư AI và từng lượt nói trong buổi (theo đặc tả, mục dữ liệu "Gia sư AI").
-- Làm trước hai bảng này (chưa làm ai_feedback, ai_memory) vì worker hội thoại đầu tiên cần chỗ ghi kết quả; phần còn lại làm cùng
-- vòng đời buổi luyện. API tạo và kết thúc buổi chưa có: đến lúc đó các cột dưới đây mới được dùng đủ.
CREATE TABLE ai_session (
    id                  UUID PRIMARY KEY,
    user_id             BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    scenario_id         VARCHAR(40)  NOT NULL REFERENCES scenario (id),
    scenario_level      VARCHAR(2)   NOT NULL,
    user_level_at_start VARCHAR(2)   NOT NULL,
    counts_for_level    BOOLEAN      NOT NULL,                      -- chủ đề ngang hoặc khó hơn trình độ lúc bắt đầu
    mode                VARCHAR(10)  NOT NULL,                      -- TURN | HANDSFREE
    correction_mode     VARCHAR(10)  NOT NULL,                      -- IMMEDIATE | END
    status              VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',     -- ACTIVE | ENDED | ABANDONED
    resumed_from_id     UUID         REFERENCES ai_session (id),
    speaking_seconds    INT          NOT NULL DEFAULT 0,
    turn_count          INT          NOT NULL DEFAULT 0,
    started_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ended_at            TIMESTAMPTZ,
    deleted_at          TIMESTAMPTZ,
    CONSTRAINT ck_ai_session_level CHECK (scenario_level IN ('A1', 'A2', 'B1', 'B2', 'C1', 'C2')
                                      AND user_level_at_start IN ('A1', 'A2', 'B1', 'B2', 'C1', 'C2')),
    CONSTRAINT ck_ai_session_mode CHECK (mode IN ('TURN', 'HANDSFREE')),
    CONSTRAINT ck_ai_session_correction CHECK (correction_mode IN ('IMMEDIATE', 'END')),
    CONSTRAINT ck_ai_session_status CHECK (status IN ('ACTIVE', 'ENDED', 'ABANDONED'))
);

-- Lịch sử của một người (mới nhất trước) và "mỗi người một buổi đang chạy".
CREATE INDEX ix_ai_session_user ON ai_session (user_id, started_at DESC);
CREATE INDEX ix_ai_session_active ON ai_session (user_id) WHERE status = 'ACTIVE';

CREATE TABLE ai_turn (
    id               BIGSERIAL PRIMARY KEY,
    session_id       UUID         NOT NULL REFERENCES ai_session (id) ON DELETE CASCADE,
    turn_index       INT          NOT NULL,
    learner_text     TEXT,
    stt_confidence   REAL,
    speaking_seconds REAL,
    ai_reply         TEXT,
    correction       JSONB,                                          -- {has_error,error_count,error_type,corrected,explanation_vi,confidence}
    provider         VARCHAR(10),                                    -- FREE_API | OLLAMA | FAKE (bản giả dùng khi thử)
    model_name       VARCHAR(60),
    ttft_ms          INT,
    latency_ms       INT,
    tokens_in        INT,
    tokens_out       INT,
    prompt_version   VARCHAR(20),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    -- Khóa để RabbitMQ gửi lặp một việc cũng không tạo hai lượt: worker ghi bằng INSERT ... ON CONFLICT DO NOTHING.
    CONSTRAINT uq_ai_turn UNIQUE (session_id, turn_index)
);
