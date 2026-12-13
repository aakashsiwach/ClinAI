-- Phase 12: controlled eCRF amendments and re-authenticated electronic signatures.
ALTER TABLE clinical_observations
    ADD COLUMN superseded_at TIMESTAMPTZ,
    ADD COLUMN superseded_by_submission_id UUID REFERENCES ecrf_submissions(id);
CREATE INDEX idx_observations_active_history
    ON clinical_observations(study_id,participant_id,observation_code,observed_at DESC)
    WHERE superseded_at IS NULL;

CREATE TABLE ecrf_amendments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    original_submission_id UUID NOT NULL REFERENCES ecrf_submissions(id),
    replacement_submission_id UUID REFERENCES ecrf_submissions(id),
    requested_data_json JSONB NOT NULL,
    reason TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    requested_by UUID NOT NULL REFERENCES app_users(id),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by UUID REFERENCES app_users(id),
    decided_at TIMESTAMPTZ,
    decision_reason TEXT,
    CHECK ((status='PENDING' AND decided_at IS NULL AND decided_by IS NULL)
        OR (status<>'PENDING' AND decided_at IS NOT NULL AND decided_by IS NOT NULL))
);
CREATE INDEX idx_ecrf_amendments_study_status
    ON ecrf_amendments(study_id,status,requested_at DESC);
CREATE INDEX idx_ecrf_amendments_submission
    ON ecrf_amendments(original_submission_id,requested_at DESC);

CREATE TABLE electronic_signatures (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    amendment_id UUID NOT NULL REFERENCES ecrf_amendments(id),
    signed_by UUID NOT NULL REFERENCES app_users(id),
    signature_meaning TEXT NOT NULL CHECK (signature_meaning IN
        ('AUTHORSHIP','REVIEW_APPROVAL','REVIEW_REJECTION')),
    meaning_statement TEXT NOT NULL,
    signed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    signed_payload_hash CHAR(64) NOT NULL,
    authentication_method TEXT NOT NULL DEFAULT 'PASSWORD_REAUTHENTICATION'
        CHECK (authentication_method='PASSWORD_REAUTHENTICATION'),
    UNIQUE(amendment_id,signature_meaning)
);
CREATE INDEX idx_electronic_signatures_study_time
    ON electronic_signatures(study_id,signed_at DESC);

-- Only one open correction proposal may target a given immutable submission.
CREATE UNIQUE INDEX uq_ecrf_one_pending_amendment
    ON ecrf_amendments(original_submission_id) WHERE status='PENDING';
