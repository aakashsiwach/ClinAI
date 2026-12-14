-- A closed study cannot be reopened by changing its lifecycle status.
CREATE OR REPLACE FUNCTION prevent_closed_study_reopen()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status::text IN ('COMPLETED', 'ARCHIVED')
       AND NEW.status::text NOT IN ('COMPLETED', 'ARCHIVED') THEN
        RAISE EXCEPTION 'Closed study % cannot be reopened', OLD.id
            USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_prevent_closed_study_reopen
BEFORE UPDATE OF status ON studies
FOR EACH ROW
EXECUTE FUNCTION prevent_closed_study_reopen();
