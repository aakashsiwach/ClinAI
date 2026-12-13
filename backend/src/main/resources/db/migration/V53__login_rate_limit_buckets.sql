-- Persistent login throttling buckets shared across application instances.
-- Only SHA-256 bucket keys are stored; raw email addresses and IP addresses are not persisted.
CREATE TABLE auth_login_attempt_buckets (
    bucket_key CHAR(64) PRIMARY KEY,
    window_started_at TIMESTAMPTZ NOT NULL,
    failed_attempts INTEGER NOT NULL CHECK (failed_attempts >= 0),
    locked_until TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_auth_login_attempt_lock ON auth_login_attempt_buckets(locked_until)
    WHERE locked_until IS NOT NULL;
