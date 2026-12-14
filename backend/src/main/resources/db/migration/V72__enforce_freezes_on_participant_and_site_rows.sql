CREATE OR REPLACE FUNCTION prevent_frozen_study_data_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    old_data JSONB;
    new_data JSONB;
    blocked BOOLEAN := FALSE;
BEGIN
    IF TG_OP IN ('UPDATE','DELETE') THEN
        old_data := to_jsonb(OLD);
        IF TG_TABLE_NAME='participants' THEN
            old_data := old_data || jsonb_build_object('participant_id', OLD.id);
        ELSIF TG_TABLE_NAME='trial_sites' THEN
            old_data := old_data || jsonb_build_object('site_id', OLD.id);
        END IF;
        blocked := is_study_row_frozen(old_data, OLD.study_id);
    END IF;

    IF TG_OP IN ('INSERT','UPDATE') THEN
        new_data := to_jsonb(NEW);
        IF TG_TABLE_NAME='participants' THEN
            new_data := new_data || jsonb_build_object('participant_id', NEW.id);
        ELSIF TG_TABLE_NAME='trial_sites' THEN
            new_data := new_data || jsonb_build_object('site_id', NEW.id);
        END IF;
        blocked := blocked OR is_study_row_frozen(new_data, NEW.study_id);
    END IF;

    IF blocked THEN
        RAISE EXCEPTION 'Data is frozen for the study or site/participant scope'
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
