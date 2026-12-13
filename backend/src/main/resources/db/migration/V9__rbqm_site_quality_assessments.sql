CREATE TABLE rbqm_thresholds (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 indicator_code TEXT NOT NULL CHECK(indicator_code IN ('AGED_UNRESOLVED_QUERIES','HIGH_CRITICAL_UNRESOLVED','FLAGGED_VALIDATION_RATE')),
 warning_threshold NUMERIC(12,4) NOT NULL CHECK(warning_threshold>=0),
 critical_threshold NUMERIC(12,4) NOT NULL CHECK(critical_threshold>=warning_threshold),
 updated_by UUID REFERENCES app_users(id), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(study_id,indicator_code));
CREATE TABLE rbqm_assessments (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 assessed_by UUID REFERENCES app_users(id), assessed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 status TEXT NOT NULL CHECK(status IN ('GREEN','AMBER','RED')),
 site_count INTEGER NOT NULL, sites_green INTEGER NOT NULL, sites_amber INTEGER NOT NULL, sites_red INTEGER NOT NULL,
 methodology_version TEXT NOT NULL DEFAULT '1.0');
CREATE INDEX idx_rbqm_assessments_study_time ON rbqm_assessments(study_id,assessed_at DESC);
CREATE TABLE rbqm_site_findings (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), assessment_id UUID NOT NULL REFERENCES rbqm_assessments(id),
 study_id UUID NOT NULL REFERENCES studies(id), site_id UUID NOT NULL, indicator_code TEXT NOT NULL,
 observed_value NUMERIC(14,4) NOT NULL, warning_threshold NUMERIC(12,4) NOT NULL,
 critical_threshold NUMERIC(12,4) NOT NULL, status TEXT NOT NULL CHECK(status IN ('GREEN','AMBER','RED')),
 evidence_json JSONB NOT NULL, FOREIGN KEY(site_id,study_id) REFERENCES trial_sites(id,study_id),
 UNIQUE(assessment_id,site_id,indicator_code));
CREATE INDEX idx_rbqm_findings_assessment_site ON rbqm_site_findings(assessment_id,site_id);
CREATE TABLE rbqm_assessment_reviews (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), assessment_id UUID NOT NULL REFERENCES rbqm_assessments(id),
 study_id UUID NOT NULL REFERENCES studies(id), reviewed_by UUID NOT NULL REFERENCES app_users(id),
 decision TEXT NOT NULL CHECK(decision IN ('ACKNOWLEDGED','ACTION_REQUIRED')),
 review_note TEXT NOT NULL, reviewed_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE INDEX idx_rbqm_reviews_assessment ON rbqm_assessment_reviews(assessment_id,reviewed_at DESC);