-- External checkpoint receipts are evidence and must remain append-only.
CREATE UNIQUE INDEX uq_audit_checkpoint_external_receipt
    ON audit_checkpoint_receipts(external_receipt);

CREATE OR REPLACE FUNCTION clinai_checkpoint_receipt_immutable()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'External audit checkpoint receipts are append-only';
END;
$$;

CREATE TRIGGER trg_checkpoint_receipt_no_update
BEFORE UPDATE ON audit_checkpoint_receipts
FOR EACH ROW EXECUTE FUNCTION clinai_checkpoint_receipt_immutable();

CREATE TRIGGER trg_checkpoint_receipt_no_delete
BEFORE DELETE ON audit_checkpoint_receipts
FOR EACH ROW EXECUTE FUNCTION clinai_checkpoint_receipt_immutable();
