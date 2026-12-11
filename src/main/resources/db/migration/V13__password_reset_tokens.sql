-- V13: Self-service password reset tokens for the "Forgot password" flow.

CREATE TABLE password_reset_token (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES app_user (id),
    token_hash  VARCHAR(64)  NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ux_password_reset_token_hash UNIQUE (token_hash)
);

CREATE INDEX ix_password_reset_token_user ON password_reset_token (user_id, created_at DESC);
