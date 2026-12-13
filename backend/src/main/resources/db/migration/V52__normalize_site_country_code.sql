-- Normalize the legacy fixed-width ISO country code to VARCHAR(2).
-- The JPA model uses String/VARCHAR; trim CHAR padding without changing country values.
ALTER TABLE trial_sites
    ALTER COLUMN country_code TYPE VARCHAR(2)
    USING NULLIF(btrim(country_code), '');
