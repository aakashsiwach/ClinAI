-- Phase 13: automatically hash-chain every new audit event and prevent mutation.
ALTER TABLE audit_logs
    ADD COLUMN chain_sequence BIGINT,
    ADD COLUMN previous_hash CHAR(64),
    ADD COLUMN event_hash CHAR(64);

CREATE UNIQUE INDEX uq_audit_study_chain_sequence
    ON audit_logs(study_id, chain_sequence)
    WHERE study_id IS NOT NULL AND chain_sequence IS NOT NULL;

CREATE INDEX idx_audit_study_time
    ON audit_logs(study_id, occurred_at DESC, id DESC);

CREATE OR REPLACE FUNCTION clinai_audit_chain_insert()
RETURNS TRIGGER AS $$
DECLARE
    latest_sequence BIGINT;
    latest_hash CHAR(64);
    payload TEXT;
BEGIN
    IF NEW.study_id IS NULL THEN
        RAISE EXCEPTION 'Phase 13 audit events must be associated with a study';
    END IF;

    -- Serialize writers per study so concurrent transactions cannot fork the chain.
    PERFORM pg_advisory_xact_lock(hashtextextended(NEW.study_id::text, 0));

    SELECT chain_sequence, event_hash
      INTO latest_sequence, latest_hash
      FROM audit_logs
     WHERE study_id = NEW.study_id AND chain_sequence IS NOT NULL
     ORDER BY chain_sequence DESC
     LIMIT 1;

    NEW.chain_sequence := COALESCE(latest_sequence, 0) + 1;
    NEW.previous_hash := COALESCE(latest_hash, repeat('0', 64));

    payload := concat_ws('|',
        NEW.id::text, NEW.study_id::text, COALESCE(NEW.actor_user_id::text, ''),
        NEW.action, NEW.entity_type, COALESCE(NEW.entity_id::text, ''),
        NEW.occurred_at::text, COALESCE(NEW.correlation_id::text, ''),
        COALESCE(NEW.before_json::text, ''), COALESCE(NEW.after_json::text, ''),
        COALESCE(NEW.reason, ''), NEW.chain_sequence::text, NEW.previous_hash);

    NEW.event_hash := encode(digest(payload, 'sha256'), 'hex');
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_chain_insert
BEFORE INSERT ON audit_logs
FOR EACH ROW EXECUTE FUNCTION clinai_audit_chain_insert();

CREATE OR REPLACE FUNCTION clinai_audit_immutable()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Audit log rows are append-only and cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_no_update
BEFORE UPDATE ON audit_logs
FOR EACH ROW EXECUTE FUNCTION clinai_audit_immutable();

CREATE TRIGGER trg_audit_no_delete
BEFORE DELETE ON audit_logs
FOR EACH ROW EXECUTE FUNCTION clinai_audit_immutable();

COMMENT ON COLUMN audit_logs.event_hash IS
    'SHA-256 hash chained to the preceding event in the same study; detects accidental or unauthorized row alteration when independently verified.';
COMMENT ON COLUMN audit_logs.chain_sequence IS
    'Monotonic per-study sequence assigned under a transaction-scoped advisory lock.';
