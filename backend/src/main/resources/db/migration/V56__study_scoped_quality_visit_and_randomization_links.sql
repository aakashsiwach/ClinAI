-- Close additional cross-study reference paths found in the phase migration review.
ALTER TABLE rbqm_assessments
    ADD CONSTRAINT uq_rbqm_assessments_id_study UNIQUE (id, study_id);
ALTER TABLE randomization_slots
    ADD CONSTRAINT uq_randomization_slots_id_study UNIQUE (id, study_id);

ALTER TABLE rbqm_site_findings
    ADD CONSTRAINT fk_rbqm_findings_assessment_study
    FOREIGN KEY (assessment_id, study_id) REFERENCES rbqm_assessments(id, study_id);

ALTER TABLE rbqm_assessment_reviews
    ADD CONSTRAINT fk_rbqm_reviews_assessment_study
    FOREIGN KEY (assessment_id, study_id) REFERENCES rbqm_assessments(id, study_id);

ALTER TABLE protocol_deviations
    ADD CONSTRAINT fk_protocol_deviations_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id);

ALTER TABLE randomization_audit
    ADD CONSTRAINT fk_randomization_audit_slot_study
    FOREIGN KEY (slot_id, study_id) REFERENCES randomization_slots(id, study_id);

ALTER TABLE specimens
    ADD CONSTRAINT fk_specimens_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id);

ALTER TABLE laboratory_results
    ADD CONSTRAINT fk_laboratory_results_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id);

CREATE INDEX idx_rbqm_findings_study_assessment ON rbqm_site_findings(study_id, assessment_id);
CREATE INDEX idx_rbqm_reviews_study_assessment ON rbqm_assessment_reviews(study_id, assessment_id);
CREATE INDEX idx_protocol_deviations_study_visit ON protocol_deviations(study_id, visit_id);
CREATE INDEX idx_specimens_study_visit ON specimens(study_id, visit_id);
CREATE INDEX idx_laboratory_results_study_visit ON laboratory_results(study_id, visit_id);
