ALTER TABLE data_export_jobs
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN processing_started_at TIMESTAMPTZ;

ALTER TABLE study_notifications
    ADD COLUMN processing_started_at TIMESTAMPTZ;
