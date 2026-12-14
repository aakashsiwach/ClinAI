ALTER TABLE user_mfa_credentials
    ADD COLUMN enrollment_attempts SMALLINT NOT NULL DEFAULT 0
        CHECK (enrollment_attempts BETWEEN 0 AND 5);
