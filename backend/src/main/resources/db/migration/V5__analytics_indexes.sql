CREATE INDEX IF NOT EXISTS idx_validation_study_evaluated ON validation_results(study_id, evaluated_at);
CREATE INDEX IF NOT EXISTS idx_queries_study_created ON data_queries(study_id, created_at);
CREATE INDEX IF NOT EXISTS idx_coding_suggestions_study_created ON coding_suggestions(study_id, created_at);
CREATE INDEX IF NOT EXISTS idx_ai_review_study_created ON ai_review_logs(study_id, created_at);
CREATE INDEX IF NOT EXISTS idx_observations_study_created ON clinical_observations(study_id, created_at);
CREATE INDEX IF NOT EXISTS idx_participants_study_status ON participants(study_id, status);
