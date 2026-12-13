-- Enforce study ownership for schedule changes, consent forms and integration messages.
ALTER TABLE consent_forms
    ADD CONSTRAINT uq_consent_forms_id_study UNIQUE (id, study_id);
ALTER TABLE integration_endpoints
    ADD CONSTRAINT uq_integration_endpoints_id_study UNIQUE (id, study_id);

ALTER TABLE visit_schedule_changes
    ADD CONSTRAINT fk_visit_schedule_changes_visit_study
    FOREIGN KEY (visit_id, study_id) REFERENCES participant_visits(id, study_id);

ALTER TABLE participant_consents
    ADD CONSTRAINT fk_participant_consents_form_study
    FOREIGN KEY (consent_form_id, study_id) REFERENCES consent_forms(id, study_id);

ALTER TABLE integration_messages
    ADD CONSTRAINT fk_integration_messages_endpoint_study
    FOREIGN KEY (endpoint_id, study_id) REFERENCES integration_endpoints(id, study_id);

CREATE INDEX idx_visit_schedule_changes_study_visit ON visit_schedule_changes(study_id, visit_id);
CREATE INDEX idx_participant_consents_study_form ON participant_consents(study_id, consent_form_id);
CREATE INDEX idx_integration_messages_study_endpoint ON integration_messages(study_id, endpoint_id);
