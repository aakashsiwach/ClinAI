-- Enforce closeout at the database boundary for study-owned records.
-- Audit and closeout evidence remain writable so the final decision is traceable.
CREATE OR REPLACE FUNCTION prevent_closed_study_data_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    target_study_id UUID;
    current_status TEXT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        target_study_id := OLD.study_id;
    ELSE
        target_study_id := NEW.study_id;
    END IF;

    IF target_study_id IS NULL THEN
        IF TG_OP = 'DELETE' THEN
            RETURN OLD;
        END IF;
        RETURN NEW;
    END IF;

    SELECT status::text INTO current_status
    FROM studies WHERE id = target_study_id;

    IF current_status IN ('COMPLETED', 'ARCHIVED') THEN
        RAISE EXCEPTION 'Study % is closed; data mutations are not allowed', target_study_id
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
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
              'study_closeout_checklists',
              'study_closeout_reviews',
              'audit_logs'
          )
    LOOP
        EXECUTE format(
            'DROP TRIGGER IF EXISTS trg_prevent_closed_study_mutation ON %I.%I',
            target.table_schema, target.table_name
        );
        EXECUTE format(
            'CREATE TRIGGER trg_prevent_closed_study_mutation
             BEFORE INSERT OR UPDATE OR DELETE ON %I.%I
             FOR EACH ROW EXECUTE FUNCTION prevent_closed_study_data_mutation()',
            target.table_schema, target.table_name
        );
    END LOOP;
END;
$$;
