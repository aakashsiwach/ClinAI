-- V51: enforce study ownership at the database boundary for legacy and new records.
ALTER TABLE participant_visits
    ADD CONSTRAINT uq_participant_visits_id_study UNIQUE (id, study_id);

ALTER TABLE monitoring_actions
    ADD CONSTRAINT uq_monitoring_actions_id_study UNIQUE (id, study_id);

ALTER TABLE deviation_actions
    ADD CONSTRAINT uq_deviation_actions_id_study UNIQUE (id, study_id);

-- Existing rows are validated when Flyway applies this migration. Any failure means
-- cross-study records exist and must be reconciled rather than silently accepted.
ALTER TABLE visit_window_assessments
    ADD CONSTRAINT fk_visit_window_assessment_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id);

ALTER TABLE monitoring_action_escalations
    ADD CONSTRAINT fk_monitoring_escalation_action_study
    FOREIGN KEY (monitoring_action_id, study_id) REFERENCES monitoring_actions(id, study_id);

ALTER TABLE capa_effectiveness_checks
    ADD CONSTRAINT fk_capa_effectiveness_action_study
    FOREIGN KEY (deviation_action_id, study_id) REFERENCES deviation_actions(id, study_id);

ALTER TABLE site_delegations
    ADD CONSTRAINT fk_site_delegations_site_study
    FOREIGN KEY (site_id, study_id) REFERENCES trial_sites(id, study_id);

ALTER TABLE source_verifications
    ADD CONSTRAINT fk_source_verifications_site_study
    FOREIGN KEY (site_id, study_id) REFERENCES trial_sites(id, study_id);

CREATE INDEX idx_visit_window_assessments_study_visit ON visit_window_assessments(study_id, visit_id);
CREATE INDEX idx_monitoring_escalations_study_action ON monitoring_action_escalations(study_id, monitoring_action_id);
CREATE INDEX idx_capa_effectiveness_study_action ON capa_effectiveness_checks(study_id, deviation_action_id);
