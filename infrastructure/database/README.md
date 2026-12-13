# Database foundation

This directory contains the initial PostgreSQL schema for ClinAI.

## Apply locally

Run against a **disposable local development database**:

```bash
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f infrastructure/database/schema.sql
```

The schema uses PostgreSQL UUIDs, JSONB, enums, foreign keys, and indexes. It is an initial domain model and will evolve through versioned migrations before application services depend on it.

## Modeling notes

- Participant identifiers are study-scoped pseudonymous codes. Do not store direct identifiers or real patient data in this demo.
- Study/site relationships are constrained with composite foreign keys to prevent cross-study references.
- eCRF definitions are versioned; submissions retain the form version used at entry.
- Validation rules are versioned, and each result records the rule that evaluated the data.
- AI outputs and human decisions are recorded separately. AI suggestions do not silently modify clinical records.
- Audit rows are intended as append-only records. Production enforcement requires database permissions, controlled procedures, retention policies, and audit review; this schema alone does not make records immutable.
- Terminology dictionary content is not bundled. Use appropriately licensed MedDRA and WHO Drug data.

## Next database work

1. Add Flyway or Liquibase migrations.
2. Add automated migration tests and representative synthetic seed data.
3. Define row-level authorization strategy and study/site access checks.
4. Add controlled electronic-signature workflows if required by the intended use.
