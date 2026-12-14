-- Authentication hardening, durable delivery queues, export artifacts and external audit receipts.
CREATE TABLE user_mfa_credentials (
    user_id UUID PRIMARY KEY REFERENCES app_users(id) ON DELETE CASCADE,
    secret_ciphertext TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    enrolled_at TIMESTAMPTZ,
    last_verified_step BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE mfa_login_challenges (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    challenge_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    attempts SMALLINT NOT NULL DEFAULT 0,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_mfa_challenge_expiry ON mfa_login_challenges(expires_at);

CREATE TABLE password_reset_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_password_reset_expiry ON password_reset_tokens(expires_at);

CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    family_id UUID NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    consumed_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    replaced_by UUID REFERENCES refresh_tokens(id),
    created_ip INET
);
CREATE INDEX idx_refresh_family ON refresh_tokens(family_id);
CREATE INDEX idx_refresh_user ON refresh_tokens(user_id);

ALTER TABLE data_export_jobs
    ADD COLUMN artifact_sha256 CHAR(64),
    ADD COLUMN artifact_size_bytes BIGINT,
    ADD COLUMN encryption_key_id TEXT,
    ADD COLUMN download_token_hash CHAR(64),
    ADD COLUMN download_count INTEGER NOT NULL DEFAULT 0;

ALTER TABLE integration_messages
    ADD COLUMN payload_json JSONB,
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ,
    ADD COLUMN last_attempt_at TIMESTAMPTZ,
    ADD COLUMN response_status INTEGER,
    ADD COLUMN response_hash CHAR(64);
ALTER TABLE integration_messages DROP CONSTRAINT integration_messages_status_check;
ALTER TABLE integration_messages ADD CONSTRAINT integration_messages_status_check
    CHECK(status IN ('RECEIVED','VALIDATED','REJECTED','QUEUED','PROCESSING','SENT','FAILED'));

ALTER TABLE study_notifications
    ADD COLUMN channel TEXT NOT NULL DEFAULT 'IN_APP' CHECK(channel IN ('IN_APP','EMAIL')),
    ADD COLUMN delivery_status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK(delivery_status IN ('PENDING','PROCESSING','DELIVERED','FAILED')),
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ,
    ADD COLUMN delivered_at TIMESTAMPTZ,
    ADD COLUMN last_error TEXT;

CREATE TABLE audit_checkpoint_receipts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    chain_sequence BIGINT NOT NULL,
    event_hash CHAR(64) NOT NULL,
    checkpoint_payload JSONB NOT NULL,
    signature CHAR(64) NOT NULL,
    external_receipt TEXT NOT NULL,
    external_timestamp TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(study_id,chain_sequence)
);
