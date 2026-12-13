-- Enforce study ownership across core eCRF, observation, validation and query links.
-- Existing cross-study references cause this migration to fail and must be reconciled.
ALTER TABLE ecrf_submissions
    ADD CONSTRAINT uq_ecrf_submissions_id_study UNIQUE (id, study_id);
ALTER TABLE validation_results
    ADD CONSTRAINT uq_validation_results_id_study UNIQUE (id, study_id);
ALTER TABLE ecrf_amendments
    ADD CONSTRAINT uq_ecrf_amendments_id_study UNIQUE (id, study_id);

ALTER TABLE ecrf_submissions
    ADD CONSTRAINT fk_ecrf_submissions_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id);

ALTER TABLE clinical_observations
    ADD CONSTRAINT fk_observations_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id),
    ADD CONSTRAINT fk_observations_submission_study
    FOREIGN KEY (source_submission_id, study_id) REFERENCES ecrf_submissions(id, study_id);

ALTER TABLE validation_results
    ADD CONSTRAINT fk_validation_results_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id),
    ADD CONSTRAINT fk_validation_results_submission_study
    FOREIGN KEY (submission_id, study_id) REFERENCES ecrf_submissions(id, study_id);

ALTER TABLE data_queries
    ADD CONSTRAINT fk_data_queries_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id),
    ADD CONSTRAINT fk_data_queries_validation_result_study
    FOREIGN KEY (validation_result_id, study_id) REFERENCES validation_results(id, study_id);

ALTER TABLE ecrf_amendments
    ADD CONSTRAINT fk_ecrf_amendments_original_submission_study
    FOREIGN KEY (original_submission_id, study_id) REFERENCES ecrf_submissions(id, study_id),
    ADD CONSTRAINT fk_ecrf_amendments_replacement_submission_study
    FOREIGN KEY (replacement_submission_id, study_id) REFERENCES ecrf_submissions(id, study_id);

ALTER TABLE electronic_signatures
    ADD CONSTRAINT fk_electronic_signatures_amendment_study
    FOREIGN KEY (amendment_id, study_id) REFERENCES ecrf_amendments(id, study_id);

CREATE INDEX idx_ecrf_submissions_study_visit ON ecrf_submissions(study_id, visit_id);
CREATE INDEX idx_observations_study_visit ON clinical_observations(study_id, visit_id);
CREATE INDEX idx_validation_results_study_visit ON validation_results(study_id, visit_id);
CREATE INDEX idx_data_queries_study_visit ON data_queries(study_id, visit_id);
