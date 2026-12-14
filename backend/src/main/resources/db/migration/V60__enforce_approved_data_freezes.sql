-- Enforce approved study/site/participant data freezes at the database boundary.
CREATE OR REPLACE FUNCTION prevent_frozen_study_data_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    row_data JSONB;
    target_study_id UUID;
    target_site_id UUID;
    target_participant_id UUID;
    target_visit_id UUID;
    target_submission_id UUID;
    target_source_submission_id UUID;
    blocked BOOLEAN;
BEGIN
    IF TG_OP = 'DELETE' THEN
        row_data := to_jsonb(OLD);
        target_study_id := OLD.study_id;
    ELSE
        row_data := to_jsonb(NEW);
        target_study_id := NEW.study_id;
    END IF;

    IF target_study_id IS NULL THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
        RETURN NEW;
    END IF;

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

    SELECT EXISTS (
        SELECT 1
        FROM study_data_freezes f
        WHERE f.study_id=target_study_id
          AND f.status='APPROVED'
          AND (
              f.freeze_scope='STUDY'
              OR (f.freeze_scope='SITE' AND target_site_id IS NOT NULL AND f.scope_id=target_site_id)
              OR (f.freeze_scope='PARTICIPANT' AND target_participant_id IS NOT NULL
                  AND f.scope_id=target_participant_id)
          )
    ) INTO blocked;

    IF blocked THEN
        RAISE EXCEPTION 'Data is frozen for study % at the requested scope', target_study_id
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;

DO $$
DECLARE
    target RECORD;
BEGIN
    FOR target IN
        SELECT c.table_schema, c.table_name
        FROM information_schema.columns c
        JOIN information_schema.tables t
          ON t.table_schema = c.table_schema AND t.table_name = c.table_name
        WHERE c.column_name = 'study_id'
          AND c.table_schema = 'public'
          AND t.table_type = 'BASE TABLE'
          AND c.table_name NOT IN (
              'studies',
              'study_data_freezes',
              'study_closeout_checklists',
              'study_closeout_reviews',
              'audit_logs'
          )
    LOOP
        EXECUTE format(
            'DROP TRIGGER IF EXISTS trg_prevent_frozen_study_mutation ON %I.%I',
            target.table_schema, target.table_name
        );
        EXECUTE format(
            'CREATE TRIGGER trg_prevent_frozen_study_mutation
             BEFORE INSERT OR UPDATE OR DELETE ON %I.%I
             FOR EACH ROW EXECUTE FUNCTION prevent_frozen_study_data_mutation()',
            target.table_schema, target.table_name
        );
    END LOOP;
END;
$$;
