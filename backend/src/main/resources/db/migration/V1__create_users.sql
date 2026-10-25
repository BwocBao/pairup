CREATE TABLE users (
    id                  BIGSERIAL PRIMARY KEY,
    email               VARCHAR(255) NOT NULL,
    password_hash       VARCHAR(100) NOT NULL,
    display_name        VARCHAR(50)  NOT NULL,
    role                VARCHAR(10)  NOT NULL DEFAULT 'USER',
    status              VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',
    level               VARCHAR(2)   NOT NULL,
    goals               TEXT[]       NOT NULL DEFAULT '{}',
    daily_goal_minutes  INTEGER      NOT NULL DEFAULT 10,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_email UNIQUE (email)
);