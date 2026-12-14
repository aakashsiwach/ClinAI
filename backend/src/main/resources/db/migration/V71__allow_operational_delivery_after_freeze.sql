-- Operational delivery queues must remain processable after a data freeze or study closeout.
-- This does not unlock clinical records; only queue metadata and delivery state are exempt.
DO $$
DECLARE target RECORD;
BEGIN
    FOR target IN
        SELECT table_name FROM (VALUES
            ('data_export_jobs'),
            ('integration_messages'),
            ('study_notifications')
        ) AS t(table_name)
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_prevent_closed_study_mutation ON public.%I',target.table_name);
        EXECUTE format('DROP TRIGGER IF EXISTS trg_prevent_frozen_study_mutation ON public.%I',target.table_name);
    END LOOP;
END;
$$;
