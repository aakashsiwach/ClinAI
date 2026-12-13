-- Phase 16: protocol deviation reporting, impact assessment and CAPA tracking.
CREATE TABLE protocol_deviations (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 site_id UUID NOT NULL, participant_id UUID, visit_id UUID,
 deviation_code TEXT NOT NULL, category TEXT NOT NULL CHECK(category IN
 ('ELIGIBILITY','INFORMED_CONSENT','VISIT_WINDOW','PROCEDURE','SAFETY_REPORTING','INVESTIGATIONAL_PRODUCT','DATA_INTEGRITY','OTHER')),
 description TEXT NOT NULL, occurrence_date DATE NOT NULL, discovered_date DATE NOT NULL,
 severity TEXT NOT NULL DEFAULT 'MEDIUM' CHECK(severity IN ('LOW','MEDIUM','HIGH','CRITICAL')),
 impact_assessment TEXT, immediate_action TEXT,
 status TEXT NOT NULL DEFAULT 'REPORTED' CHECK(status IN ('REPORTED','UNDER_REVIEW','ACTION_REQUIRED','CLOSED')),
 reported_by UUID NOT NULL REFERENCES app_users(id), reviewed_by UUID REFERENCES app_users(id),
 reviewed_at TIMESTAMPTZ, closure_reason TEXT, closed_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(site_id,study_id) REFERENCES trial_sites(id,study_id),
 FOREIGN KEY(participant_id,study_id) REFERENCES participants(id,study_id),
 FOREIGN KEY(visit_id) REFERENCES participant_visits(id),
 CHECK(discovered_date>=occurrence_date), UNIQUE(id,study_id));
CREATE INDEX idx_deviations_study_status_date ON protocol_deviations(study_id,status,occurrence_date DESC);
CREATE TABLE deviation_actions (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 deviation_id UUID NOT NULL, action_type TEXT NOT NULL CHECK(action_type IN ('CORRECTIVE','PREVENTIVE')),
 description TEXT NOT NULL, assigned_to UUID REFERENCES app_users(id), due_date DATE,
 status TEXT NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','IN_PROGRESS','COMPLETED','VERIFIED','CANCELLED')),
 completion_note TEXT, completed_at TIMESTAMPTZ, verified_by UUID REFERENCES app_users(id),
 verified_at TIMESTAMPTZ, created_by UUID NOT NULL REFERENCES app_users(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(deviation_id,study_id) REFERENCES protocol_deviations(id,study_id));
CREATE INDEX idx_deviation_actions_study_status_due ON deviation_actions(study_id,status,due_date);
CREATE TABLE deviation_reviews (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 deviation_id UUID NOT NULL, reviewer_id UUID NOT NULL REFERENCES app_users(id),
 decision TEXT NOT NULL CHECK(decision IN ('ACCEPT','ACTION_REQUIRED','CLOSE')),
 rationale TEXT NOT NULL, reviewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(deviation_id,study_id) REFERENCES protocol_deviations(id,study_id));
CREATE INDEX idx_deviation_reviews_deviation_time ON deviation_reviews(deviation_id,reviewed_at DESC);