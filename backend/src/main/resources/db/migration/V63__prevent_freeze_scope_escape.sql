-- Check both OLD and NEW row scope so an update cannot escape a freeze by
-- moving a record out of a frozen site/participant.
CREATE OR REPLACE FUNCTION is_study_row_frozen(row_data JSONB, target_study_id UUID)
RETURNS BOOLEAN
LANGUAGE plpgsql
AS $$
DECLARE
    target_site_id UUID;
    target_participant_id UUID;
    target_visit_id UUID;
    target_submission_id UUID;
    target_source_submission_id UUID;
BEGIN
    IF target_study_id IS NULL THEN RETURN FALSE; END IF;

    IF row_data ? 'site_id' AND NULLIF(row_data->>'site_id','') IS NOT NULL THEN
        target_site_id := (row_data->>'site_id')::UUID;
    END IF;
    IF row_data ? 'participant_id' AND NULLIF(row_data->>'participant_id','') IS NOT NULL THEN
        target_participant_id := (row_data->>'participant_id')::UUID;
    END IF;
    IF row_data ? 'visit_id' AND NULLIF(row_data->>'visit_id','') IS NOT NULL THEN
        target_visit_id := (row_data->>'visit_id')::UUID;
    END IF;
    IF row_data ? 'submission_id' AND NULLIF(row_data->>'submission_id','') IS NOT NULL THEN
        target_submission_id := (row_data->>'submission_id')::UUID;
    END IF;
    IF row_data ? 'source_submission_id' AND NULLIF(row_data->>'source_submission_id','') IS NOT NULL THEN
        target_source_submission_id := (row_data->>'source_submission_id')::UUID;
    END IF;

    IF target_participant_id IS NULL AND target_visit_id IS NOT NULL THEN
        SELECT participant_id INTO target_participant_id
        FROM participant_visits WHERE id=target_visit_id AND study_id=target_study_id;
    END IF;
    IF target_participant_id IS NULL AND target_submission_id IS NOT NULL THEN
        SELECT participant_id INTO target_participant_id
        FROM ecrf_submissions WHERE id=target_submission_id AND study_id=target_study_id;
    END IF;
    IF target_participant_id IS NULL AND target_source_submission_id IS NOT NULL THEN
        SELECT participant_id INTO target_participant_id
        FROM ecrf_submissions WHERE id=target_source_submission_id AND study_id=target_study_id;
    END IF;
    IF target_site_id IS NULL AND target_participant_id IS NOT NULL THEN
        SELECT site_id INTO target_site_id
        FROM participants WHERE id=target_participant_id AND study_id=target_study_id;
    END IF;

    RETURN EXISTS (
        SELECT 1 FROM study_data_freezes f
        WHERE f.study_id=target_study_id AND f.status='APPROVED'
          AND (
              f.freeze_scope='STUDY'
              OR (f.freeze_scope='SITE' AND target_site_id IS NOT NULL AND f.scope_id=target_site_id)
              OR (f.freeze_scope='PARTICIPANT' AND target_participant_id IS NOT NULL
                  AND f.scope_id=target_participant_id)
          )
    );
END;
$$;

CREATE OR REPLACE FUNCTION prevent_frozen_study_data_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    blocked BOOLEAN := FALSE;
BEGIN
    IF TG_OP = 'INSERT' THEN
        blocked := is_study_row_frozen(to_jsonb(NEW), NEW.study_id);
    ELSIF TG_OP = 'DELETE' THEN
        blocked := is_study_row_frozen(to_jsonb(OLD), OLD.study_id);
    ELSE
        blocked := is_study_row_frozen(to_jsonb(OLD), OLD.study_id)
            OR is_study_row_frozen(to_jsonb(NEW), NEW.study_id);
    END IF;

    IF blocked THEN
        RAISE EXCEPTION 'Data is frozen for the study or site/participant scope'
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
