-- ClinAI initial PostgreSQL schema.
-- Synthetic/demo data only. This schema is a starting point, not a validated GxP system.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TYPE study_status AS ENUM ('DRAFT', 'ACTIVE', 'PAUSED', 'COMPLETED', 'ARCHIVED');
CREATE TYPE participant_status AS ENUM ('SCREENING', 'ENROLLED', 'WITHDRAWN', 'COMPLETED');
CREATE TYPE visit_status AS ENUM ('SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'MISSED', 'CANCELLED');
CREATE TYPE query_status AS ENUM ('OPEN', 'ANSWERED', 'RESOLVED', 'CLOSED');
CREATE TYPE query_severity AS ENUM ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL');

CREATE TABLE app_users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email TEXT NOT NULL UNIQUE,
    display_name TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name TEXT NOT NULL UNIQUE,
    description TEXT
);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES app_users(id),
    role_id UUID NOT NULL REFERENCES roles(id),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE studies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    protocol_code TEXT NOT NULL UNIQUE,
    title TEXT NOT NULL,
    protocol_version TEXT NOT NULL,
    status study_status NOT NULL DEFAULT 'DRAFT',
    start_date DATE,
    end_date DATE,
    created_by UUID REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (end_date IS NULL OR start_date IS NULL OR end_date >= start_date)
);

CREATE TABLE trial_sites (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    site_code TEXT NOT NULL,
    name TEXT NOT NULL,
    country_code CHAR(2),
    timezone TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (study_id, site_code),
    UNIQUE (id, study_id)
);

CREATE TABLE study_user_access (
    study_id UUID NOT NULL REFERENCES studies(id),
    user_id UUID NOT NULL REFERENCES app_users(id),
    site_id UUID,
    access_level TEXT NOT NULL CHECK (access_level IN ('READ', 'EDIT', 'REVIEW', 'ADMIN')),
    granted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (study_id, user_id, site_id),
    FOREIGN KEY (site_id, study_id) REFERENCES trial_sites(id, study_id)
);

CREATE TABLE participants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    site_id UUID NOT NULL,
    participant_code TEXT NOT NULL,
    status participant_status NOT NULL DEFAULT 'SCREENING',
    consented_on DATE,
    enrolled_on DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (site_id, study_id) REFERENCES trial_sites(id, study_id),
    UNIQUE (study_id, participant_code),
    UNIQUE (id, study_id)
);

CREATE TABLE visit_definitions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    visit_code TEXT NOT NULL,
    name TEXT NOT NULL,
    target_day INTEGER,
    window_before_days INTEGER NOT NULL DEFAULT 0 CHECK (window_before_days >= 0),
    window_after_days INTEGER NOT NULL DEFAULT 0 CHECK (window_after_days >= 0),
    UNIQUE (study_id, visit_code),
    UNIQUE (id, study_id)
);

CREATE TABLE participant_visits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL,
    participant_id UUID NOT NULL,
    visit_definition_id UUID NOT NULL,
    scheduled_on DATE,
    performed_on DATE,
    status visit_status NOT NULL DEFAULT 'SCHEDULED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (participant_id, study_id) REFERENCES participants(id, study_id),
    FOREIGN KEY (visit_definition_id, study_id) REFERENCES visit_definitions(id, study_id),
    UNIQUE (participant_id, visit_definition_id)
);

CREATE TABLE ecrf_definitions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    form_code TEXT NOT NULL,
    name TEXT NOT NULL,
    version INTEGER NOT NULL DEFAULT 1 CHECK (version > 0),
    schema_json JSONB NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (study_id, form_code, version),
    UNIQUE (id, study_id)
);

CREATE TABLE ecrf_submissions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL,
    participant_id UUID NOT NULL,
    visit_id UUID NOT NULL,
    form_definition_id UUID NOT NULL,
    submitted_by UUID REFERENCES app_users(id),
    submitted_at TIMESTAMPTZ,
    data_json JSONB NOT NULL,
    version INTEGER NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (participant_id, study_id) REFERENCES participants(id, study_id),
    FOREIGN KEY (visit_id) REFERENCES participant_visits(id),
    FOREIGN KEY (form_definition_id, study_id) REFERENCES ecrf_definitions(id, study_id)
);

CREATE TABLE clinical_observations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    participant_id UUID NOT NULL,
    visit_id UUID NOT NULL,
    source_submission_id UUID REFERENCES ecrf_submissions(id),
    observation_code TEXT NOT NULL,
    observation_name TEXT NOT NULL,
    value_numeric NUMERIC(18,6),
    value_text TEXT,
    unit TEXT,
    observed_at TIMESTAMPTZ,
    reference_range_low NUMERIC(18,6),
    reference_range_high NUMERIC(18,6),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (participant_id, study_id) REFERENCES participants(id, study_id),
    FOREIGN KEY (visit_id) REFERENCES participant_visits(id),
    CHECK (value_numeric IS NOT NULL OR value_text IS NOT NULL),
    CHECK (reference_range_high IS NULL OR reference_range_low IS NULL OR reference_range_high >= reference_range_low)
);

CREATE TABLE validation_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    rule_code TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    rule_config JSONB NOT NULL,
    severity query_severity NOT NULL DEFAULT 'MEDIUM',
    version INTEGER NOT NULL DEFAULT 1 CHECK (version > 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (study_id, rule_code, version),
    UNIQUE (id, study_id)
);

CREATE TABLE validation_results (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL,
    rule_id UUID NOT NULL,
    participant_id UUID NOT NULL,
    visit_id UUID,
    submission_id UUID REFERENCES ecrf_submissions(id),
    status TEXT NOT NULL CHECK (status IN ('FLAGGED', 'PASSED', 'REVIEWED', 'OVERRIDDEN')),
    finding JSONB NOT NULL,
    evaluated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_by UUID REFERENCES app_users(id),
    reviewed_at TIMESTAMPTZ,
    review_comment TEXT,
    FOREIGN KEY (rule_id, study_id) REFERENCES validation_rules(id, study_id),
    FOREIGN KEY (participant_id, study_id) REFERENCES participants(id, study_id),
    FOREIGN KEY (visit_id) REFERENCES participant_visits(id)
);

CREATE TABLE data_queries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    participant_id UUID NOT NULL,
    visit_id UUID,
    validation_result_id UUID REFERENCES validation_results(id),
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    severity query_severity NOT NULL DEFAULT 'MEDIUM',
    status query_status NOT NULL DEFAULT 'OPEN',
    raised_by UUID REFERENCES app_users(id),
    assigned_to UUID REFERENCES app_users(id),
    response_text TEXT,
    resolved_by UUID REFERENCES app_users(id),
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (participant_id, study_id) REFERENCES participants(id, study_id),
    FOREIGN KEY (visit_id) REFERENCES participant_visits(id)
);

CREATE TABLE ai_review_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID REFERENCES studies(id),
    actor_user_id UUID REFERENCES app_users(id),
    entity_type TEXT NOT NULL,
    entity_id UUID,
    task_type TEXT NOT NULL,
    provider TEXT,
    model_name TEXT,
    model_version TEXT,
    prompt_version TEXT,
    input_hash TEXT,
    output_json JSONB NOT NULL,
    confidence NUMERIC(5,4) CHECK (confidence BETWEEN 0 AND 1),
    human_decision TEXT CHECK (human_decision IN ('APPROVED', 'REJECTED', 'MODIFIED', 'PENDING')),
    decided_by UUID REFERENCES app_users(id),
    decided_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID REFERENCES studies(id),
    actor_user_id UUID REFERENCES app_users(id),
    action TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id UUID,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    correlation_id UUID,
    before_json JSONB,
    after_json JSONB,
    reason TEXT
);

CREATE INDEX idx_sites_study ON trial_sites(study_id);
CREATE INDEX idx_participants_study_site ON participants(study_id, site_id);
CREATE INDEX idx_visits_participant_date ON participant_visits(participant_id, scheduled_on);
CREATE INDEX idx_submissions_participant ON ecrf_submissions(participant_id, created_at DESC);
CREATE INDEX idx_observations_participant_time ON clinical_observations(participant_id, observed_at DESC);
CREATE INDEX idx_validation_study_status ON validation_results(study_id, status, evaluated_at DESC);
CREATE INDEX idx_queries_study_status ON data_queries(study_id, status, severity);
CREATE INDEX idx_audit_entity_time ON audit_logs(entity_type, entity_id, occurred_at DESC);
CREATE INDEX idx_ai_review_entity_time ON ai_review_logs(entity_type, entity_id, created_at DESC);
