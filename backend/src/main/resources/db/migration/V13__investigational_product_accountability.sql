-- Phase 18: investigational product inventory and accountability ledger.
CREATE TABLE investigational_products (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 product_code TEXT NOT NULL, product_name TEXT NOT NULL, dosage_form TEXT, strength TEXT,
 unit_of_measure TEXT NOT NULL, created_by UUID NOT NULL REFERENCES app_users(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(study_id,product_code), UNIQUE(id,study_id));
CREATE TABLE investigational_product_lots (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL,
 product_id UUID NOT NULL, lot_number TEXT NOT NULL, expiry_date DATE,
 storage_location TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(product_id,study_id) REFERENCES investigational_products(id,study_id),
 UNIQUE(study_id,product_id,lot_number), UNIQUE(id,study_id));
CREATE TABLE investigational_product_transactions (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL,
 product_id UUID NOT NULL, lot_id UUID NOT NULL, site_id UUID NOT NULL,
 participant_id UUID, transaction_type TEXT NOT NULL CHECK(transaction_type IN ('RECEIPT','DISPENSE','RETURN','DESTROY','ADJUSTMENT')),
 quantity NUMERIC(14,3) NOT NULL CHECK(quantity>0), transaction_date DATE NOT NULL,
 reference_code TEXT, reason TEXT, recorded_by UUID NOT NULL REFERENCES app_users(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(product_id,study_id) REFERENCES investigational_products(id,study_id),
 FOREIGN KEY(lot_id,study_id) REFERENCES investigational_product_lots(id,study_id),
 FOREIGN KEY(site_id,study_id) REFERENCES trial_sites(id,study_id),
 FOREIGN KEY(participant_id,site_id,study_id) REFERENCES participants(id,site_id,study_id));
CREATE INDEX idx_ip_transactions_stock ON investigational_product_transactions(study_id,lot_id,site_id,transaction_date);
CREATE INDEX idx_ip_transactions_participant ON investigational_product_transactions(study_id,participant_id,transaction_date);
