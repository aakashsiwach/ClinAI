# ClinAI Backend

Spring Boot 3.4.3 / Java 21 REST API for synthetic clinical-trial data. Flyway manages PostgreSQL migrations; Hibernate validates mapped schema at startup.

## Prerequisites

- Java 21
- Maven 3.9+
- PostgreSQL 15+

## Configure and run

Create a local PostgreSQL database and user, then set environment variables from this directory:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/clinai
export DB_USERNAME=clinai
export DB_PASSWORD='<local-development-password>'
export JWT_SECRET="$(openssl rand -base64 32)"
mvn spring-boot:run
```

Public self-registration is disabled by default. For a controlled local demo only, set `APP_AUTH_REGISTRATION_ENABLED=true`. Never enable public registration on an internet-facing deployment without an invitation/approval workflow, monitoring and abuse controls.

Optional AI provider configuration: `APP_AI_BASE_URL`, `APP_AI_API_KEY`, `APP_AI_MODEL`, `APP_AI_TIMEOUT_SECONDS`. Do not commit secrets or use real patient data.

## Security model

- `POST /api/v1/auth/register` and `POST /api/v1/auth/login` are public routes; registration is feature-flagged off by default.
- Other API routes require a JWT bearer token; `POST /api/v1/auth/logout` revokes the presented access token immediately across application instances.
- Passwords use BCrypt; JWT_SECRET must be Base64 that decodes to at least 32 bytes.
- Token lifetime is limited to 1 second–24 hours (default one hour).
- Study-scoped controllers enforce READ / EDIT / REVIEW; ADMIN users receive cross-study access. Study-wide and site-scoped grants can be managed by a study ADMIN through `/api/v1/studies/{studyId}/access-grants`; migration V62 allows a nullable site scope while enforcing uniqueness for each user/scope. Explicit site-scoped grants are supported for participant, eCRF submission, data-query, validation, safety-event, monitoring, investigational-product transaction, specimen, laboratory result, eligibility, concomitant medication, ePRO response, screening, discontinuation, delegation, SDV, visit-schedule and visit-window workflows. A site grant never authorizes unfiltered study-wide listing; endpoints without explicit site-aware filtering remain study-wide only.
- Study creation requires platform ADMIN; self-registration does not grant study access.
- Login failures are throttled in PostgreSQL by normalized account and remote IP: five failures within a 15-minute window trigger a 15-minute lockout. This is shared across application instances; deploy behind a trusted proxy that supplies a correctly resolved client address. Expired bucket cleanup and operational alerting still need deployment-level configuration.
- There is no refresh-token issuance/rotation, MFA or password-reset flow yet. Add these before external deployment.

## Database integrity

Migration V52 normalizes `trial_sites.country_code` to `VARCHAR(2)` to match the JPA model. Migration V53 adds persistent login-throttling buckets. Migration V54 adds persistent access-token revocation. Migration V55 adds composite study-scoped foreign keys across core eCRF submissions, observations, validation results, data queries, amendments and signatures. Migrations V56–V58 extend this protection to RBQM assessments, deviations, randomization, specimens, lab results, visit scheduling, consent, integration endpoints and deviation impact assessments. Migration V59 installs database triggers on study-owned tables: an approved closeout moves the study to `COMPLETED`, and subsequent inserts, updates or deletes of study data are rejected at the database boundary. Closeout checklist/review evidence and audit logs remain writable for traceability. Migration V61 also prevents changing a `COMPLETED` or `ARCHIVED` study back to an open status. Migration V60 enforces approved study-, site- and participant-level data freezes for rows with resolvable study/site/participant context; release removes the restriction. Migration V63 checks both old and new row scope on updates, preventing a record from escaping a freeze by changing its site or participant reference. Freeze requests validate scope ownership and use site-scoped authorization where applicable. Records without a resolvable site/participant relationship are not covered by narrower site/participant freezes; a study-wide freeze covers all study-owned rows. Migration V51 adds composite foreign keys to prevent cross-study references for visit-window assessments, monitoring escalations, CAPA effectiveness checks, site delegations and SDV records. It will fail if existing data contains cross-study relationships; reconcile those records explicitly before deployment. Polymorphic references (for example generic `entity_type`/`entity_id` fields and freeze scope IDs) cannot be protected by ordinary foreign keys and require application-level type-aware validation. Phase-specific relationships still require ongoing review. V51 and V55 fail on existing cross-study links rather than silently preserving them.

## Build, unit tests and migration integration test

```bash
mvn clean verify
```

Unit tests run during the test phase. The Failsafe integration test `DatabaseMigrationIT` starts the application against PostgreSQL and verifies Flyway history, study-scoped constraints, study-wide and site-scoped grant behavior, freeze enforcement (including scope-escape protection), closed-study write locks and audit triggers. Set DB_URL, DB_USERNAME, DB_PASSWORD and JWT_SECRET before running verify. GitHub Actions supplies a disposable PostgreSQL service for this test.

## Audit trail

The audit table has insert-time per-study hash chaining and database triggers that reject UPDATE and DELETE. This detects tampering but is not independently tamper-proof against a database owner/superuser. Production designs should export signed checkpoints to independently controlled immutable storage and monitor privileged database access.

## Phase documentation and regulatory boundary

See PHASE-1.md through PHASE-50.md. ClinAI is an educational development scaffold, not validated for GxP, 21 CFR Part 11, HIPAA production processing or clinical decision-making. Use synthetic data only.
