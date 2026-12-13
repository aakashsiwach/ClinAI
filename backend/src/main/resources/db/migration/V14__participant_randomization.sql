-- Phase 19: controlled participant randomization allocation.
CREATE TABLE randomization_schemes (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 scheme_code TEXT NOT NULL, name TEXT NOT NULL, allocation_ratio JSONB NOT NULL,
 stratification_factors JSONB NOT NULL DEFAULT '[]'::jsonb,
 status TEXT NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','ACTIVE','PAUSED','CLOSED')),
 created_by UUID NOT NULL REFERENCES app_users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(study_id,scheme_code), UNIQUE(id,study_id));
CREATE TABLE randomization_slots (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL,
 scheme_id UUID NOT NULL, sequence_number BIGINT NOT NULL,
 allocation_code TEXT NOT NULL, stratum_key TEXT NOT NULL DEFAULT 'DEFAULT',
 assigned_participant_id UUID, assigned_at TIMESTAMPTZ, assigned_by UUID REFERENCES app_users(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(scheme_id,study_id) REFERENCES randomization_schemes(id,study_id),
 FOREIGN KEY(assigned_participant_id,study_id) REFERENCES participants(id,study_id),
 UNIQUE(scheme_id,stratum_key,sequence_number), UNIQUE(scheme_id,assigned_participant_id));
CREATE INDEX idx_randomization_slots_available ON randomization_slots(scheme_id,stratum_key,sequence_number) WHERE assigned_participant_id IS NULL;
CREATE TABLE randomization_audit (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL,
 scheme_id UUID NOT NULL, slot_id UUID NOT NULL, participant_id UUID NOT NULL,
 action TEXT NOT NULL, actor_id UUID NOT NULL REFERENCES app_users(id), occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(scheme_id,study_id) REFERENCES randomization_schemes(id,study_id),
 FOREIGN KEY(slot_id) REFERENCES randomization_slots(id),
 FOREIGN KEY(participant_id,study_id) REFERENCES participants(id,study_id));
