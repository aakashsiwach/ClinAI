-- Prevent a deviation impact assessment from referencing another study's deviation.
ALTER TABLE deviation_impact_assessments
    ADD CONSTRAINT fk_deviation_impact_deviation_study
    FOREIGN KEY (deviation_id, study_id) REFERENCES protocol_deviations(id, study_id);
CREATE INDEX idx_deviation_impact_study_deviation
    ON deviation_impact_assessments(study_id, deviation_id);
