-- Persist access-token revocations until the token's natural expiration.
CREATE TABLE revoked_access_tokens (
    token_id UUID PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (expires_at > revoked_at)
);
CREATE INDEX idx_revoked_access_tokens_expiry ON revoked_access_tokens(expires_at);
