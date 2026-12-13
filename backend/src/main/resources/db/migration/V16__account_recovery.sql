ALTER TABLE app_user ADD COLUMN email_verified_at timestamptz;
ALTER TABLE app_user ADD COLUMN credential_version bigint NOT NULL DEFAULT 0;
CREATE TABLE account_token (
    token_hash char(64) PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES app_user(id),
    purpose varchar(32) NOT NULL CHECK (purpose IN ('RESET_PASSWORD','VERIFY_EMAIL')),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz
);
CREATE INDEX account_token_user_purpose ON account_token(user_id,purpose);
CREATE TABLE account_request_limit (
    key_hash char(64) PRIMARY KEY,
    window_start timestamptz NOT NULL,
    last_request timestamptz NOT NULL,
    request_count integer NOT NULL
);
