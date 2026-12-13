-- Phase 17: adverse event and safety event capture with human review.
CREATE TABLE safety_events (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 site_id UUID NOT NULL, participant_id UUID NOT NULL, event_code TEXT NOT NULL,
 verbatim_term TEXT NOT NULL, description TEXT NOT NULL, onset_date DATE NOT NULL,
 end_date DATE, severity TEXT NOT NULL CHECK(severity IN ('MILD','MODERATE','SEVERE')),
 serious BOOLEAN NOT NULL DEFAULT false,
 seriousness_criteria TEXT[] NOT NULL DEFAULT '{}',
 expectedness TEXT NOT NULL CHECK(expectedness IN ('EXPECTED','UNEXPECTED','UNKNOWN')),
 investigator_causality TEXT NOT NULL CHECK(investigator_causality IN ('RELATED','NOT_RELATED','POSSIBLY_RELATED','UNKNOWN')),
 outcome TEXT NOT NULL CHECK(outcome IN ('RECOVERED','RECOVERING','NOT_RECOVERED','RECOVERED_WITH_SEQUELAE','FATAL','UNKNOWN')),
 status TEXT NOT NULL DEFAULT 'REPORTED' CHECK(status IN ('REPORTED','UNDER_REVIEW','FOLLOW_UP_REQUIRED','REVIEWED','CLOSED')),
 reported_by UUID NOT NULL REFERENCES app_users(id), reviewed_by UUID REFERENCES app_users(id),
 reviewer_assessment TEXT, reviewed_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(site_id,study_id) REFERENCES trial_sites(id,study_id),
 FOREIGN KEY(participant_id,site_id,study_id) REFERENCES participants(id,site_id,study_id),
 CHECK(end_date IS NULL OR end_date>=onset_date),
 CHECK(NOT serious OR cardinality(seriousness_criteria)>0),
 UNIQUE(id,study_id));
CREATE INDEX idx_safety_events_study_status ON safety_events(study_id,status,created_at DESC);
CREATE TABLE safety_event_followups (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 event_id UUID NOT NULL, followup_note TEXT NOT NULL, source_reference TEXT,
 recorded_by UUID NOT NULL REFERENCES app_users(id), recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(event_id,study_id) REFERENCES safety_events(id,study_id));
CREATE INDEX idx_safety_followups_event ON safety_event_followups(event_id,recorded_at DESC);
