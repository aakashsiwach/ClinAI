-- ClinAI V19__visit_schedule_management.sql
CREATE TABLE visit_schedule_changes(id UUID PRIMARY KEY DEFAULT gen_random_uuid(),study_id UUID NOT NULL,visit_id UUID NOT NULL,previous_date DATE,new_date DATE NOT NULL,reason TEXT NOT NULL,changed_by UUID NOT NULL REFERENCES app_users(id),changed_at TIMESTAMPTZ NOT NULL DEFAULT now(),FOREIGN KEY(visit_id) REFERENCES participant_visits(id));
CREATE INDEX idx_visit_changes_study_visit ON visit_schedule_changes(study_id,visit_id,changed_at DESC);
