-- Phase 15: monitoring plans, monitoring visits, findings and corrective actions.
CREATE TABLE monitoring_plans (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 plan_code TEXT NOT NULL, name TEXT NOT NULL, monitoring_approach TEXT NOT NULL
 CHECK(monitoring_approach IN ('ON_SITE','REMOTE','CENTRALIZED','HYBRID')),
 version INTEGER NOT NULL DEFAULT 1 CHECK(version>0), is_active BOOLEAN NOT NULL DEFAULT TRUE,
 created_by UUID REFERENCES app_users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(study_id,plan_code,version), UNIQUE(id,study_id));
CREATE TABLE monitoring_visits (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 site_id UUID NOT NULL, plan_id UUID NOT NULL, visit_type TEXT NOT NULL
 CHECK(visit_type IN ('SITE_INITIATION','INTERIM','CLOSE_OUT','FOR_CAUSE','REMOTE_REVIEW')),
 status TEXT NOT NULL DEFAULT 'PLANNED'
 CHECK(status IN ('PLANNED','CONFIRMED','IN_PROGRESS','COMPLETED','CANCELLED')),
 planned_start DATE NOT NULL, planned_end DATE NOT NULL, actual_start DATE, actual_end DATE,
 lead_monitor_id UUID REFERENCES app_users(id), visit_summary TEXT,
 created_by UUID REFERENCES app_users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(site_id,study_id) REFERENCES trial_sites(id,study_id),
 FOREIGN KEY(plan_id,study_id) REFERENCES monitoring_plans(id,study_id),
 CHECK(planned_end>=planned_start), CHECK(actual_end IS NULL OR actual_start IS NULL OR actual_end>=actual_start),
 UNIQUE(id,study_id));
CREATE INDEX idx_monitoring_visits_study_site_date ON monitoring_visits(study_id,site_id,planned_start DESC);
CREATE TABLE monitoring_findings (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 visit_id UUID NOT NULL, category TEXT NOT NULL CHECK(category IN
 ('CONSENT','PROTOCOL_COMPLIANCE','SAFETY_REPORTING','SOURCE_DATA','ESSENTIAL_DOCUMENTS','INVESTIGATIONAL_PRODUCT','DATA_QUALITY','OTHER')),
 severity TEXT NOT NULL CHECK(severity IN ('LOW','MEDIUM','HIGH','CRITICAL')),
 description TEXT NOT NULL, evidence_reference TEXT, status TEXT NOT NULL DEFAULT 'OPEN'
 CHECK(status IN ('OPEN','IN_REVIEW','CLOSED','ACCEPTED_RISK')),
 identified_by UUID REFERENCES app_users(id), identified_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 resolved_by UUID REFERENCES app_users(id), resolved_at TIMESTAMPTZ,
 FOREIGN KEY(visit_id,study_id) REFERENCES monitoring_visits(id,study_id),
 UNIQUE(id,study_id));
CREATE INDEX idx_monitoring_findings_visit_status ON monitoring_findings(visit_id,status,severity);
CREATE TABLE monitoring_actions (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 finding_id UUID NOT NULL, description TEXT NOT NULL, assigned_to UUID REFERENCES app_users(id),
 due_date DATE, status TEXT NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','IN_PROGRESS','COMPLETED','VERIFIED','CANCELLED')),
 completion_note TEXT, completed_at TIMESTAMPTZ, verified_by UUID REFERENCES app_users(id),
 verified_at TIMESTAMPTZ, created_by UUID REFERENCES app_users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(finding_id,study_id) REFERENCES monitoring_findings(id,study_id));
CREATE INDEX idx_monitoring_actions_study_status_due ON monitoring_actions(study_id,status,due_date);
