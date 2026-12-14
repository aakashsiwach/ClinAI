-- Allow explicit study-wide grants (site_id IS NULL) while keeping grant uniqueness.
ALTER TABLE study_user_access
    DROP CONSTRAINT study_user_access_pkey;

ALTER TABLE study_user_access
    ALTER COLUMN site_id DROP NOT NULL;

CREATE UNIQUE INDEX uq_study_user_access_scope
    ON study_user_access (study_id, user_id, site_id) NULLS NOT DISTINCT;
