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
export APP_CRYPTO_KEY="$(openssl rand -base64 32)"
mvn spring-boot:run
```

Public self-registration is disabled by default. For a controlled local demo only, set `APP_AUTH_REGISTRATION_ENABLED=true`. Never enable public registration on an internet-facing deployment without an invitation/approval workflow, monitoring and abuse controls.

Optional AI provider configuration: `APP_AI_BASE_URL`, `APP_AI_API_KEY`, `APP_AI_MODEL`, `APP_AI_TIMEOUT_SECONDS`. Do not commit secrets or use real patient data.

## Security model

- `POST /api/v1/auth/register` and `POST /api/v1/auth/login` are public routes; registration is feature-flagged off by default.
- Protected API routes require a JWT bearer token. Access tokens are bound to a refresh-token family; logout revokes the access token and the entire refresh-token family.
- Passwords use BCrypt. `JWT_SECRET` and `APP_CRYPTO_KEY` must each be Base64 values decoding to at least 32 bytes. Use separate randomly generated keys and store them in a secrets manager. Keep `APP_CRYPTO_KEY` stable across restarts; MFA secrets and export files cannot be decrypted after key replacement. Key rotation/re-encryption tooling is not included.
- Access-token lifetime is limited to 1 second–24 hours (default one hour). Refresh tokens are opaque, hashed at rest, single-use and rotated (default 30 days; configure `APP_AUTH_REFRESH_EXPIRATION_MS`, maximum 90 days). Reuse of a consumed token revokes its whole refresh-token family.
- TOTP MFA enrollment is available at `POST /api/v1/auth/mfa/enroll` and `POST /api/v1/auth/mfa/enable`; MFA-enabled login returns a short-lived challenge, completed at `POST /api/v1/auth/mfa/verify`. TOTP secrets are AES-GCM encrypted at rest, and enrollment/login verification attempts are throttled. Lost-device recovery is administrator-assisted; self-service recovery codes and MFA disable are not implemented.
- Password reset uses `POST /api/v1/auth/password-reset/request` and `POST /api/v1/auth/password-reset/confirm`. Tokens are random, hashed, single-use and expire after 30 minutes; issuance is capped at three per account per hour. SMTP must be configured or no reset token will be issued. Password reset revokes refresh tokens and rejects previously issued access tokens.
- Study-scoped controllers enforce READ / EDIT / REVIEW; ADMIN users receive cross-study access. Study-wide and site-scoped grants can be managed by a study ADMIN through `/api/v1/studies/{studyId}/access-grants`; migration V62 allows a nullable site scope while enforcing uniqueness for each user/scope. Explicit site-scoped grants are supported for participant, eCRF submission, data-query, validation, safety-event, monitoring, investigational-product transaction, specimen, laboratory result, eligibility, concomitant medication, ePRO response, screening, discontinuation, delegation, SDV, visit-schedule and visit-window workflows. A site grant never authorizes unfiltered study-wide listing; endpoints without explicit site-aware filtering remain study-wide only.
- Study creation requires platform ADMIN; self-registration does not grant study access.
- Login failures are throttled in PostgreSQL by normalized account and remote IP: five failures within a 15-minute window trigger a 15-minute lockout. This is shared across application instances; deploy behind a trusted proxy that supplies a correctly resolved client address. Expired buckets and authentication artifacts are purged by a scheduled cleanup worker; operational alerting still needs deployment-level configuration.
- Login failures and MFA failures share the persistent account/IP throttle. Configure trusted proxy address handling before deployment.


## Exports, integrations and notifications

- Export jobs are requested through `POST /api/v1/studies/{studyId}/exports`. Supported types are `PARTICIPANTS`, `ECRF_SUBMISSIONS`, `LAB_RESULTS` and `SAFETY_EVENTS`; an optional `filtersJson` currently supports only `participantCode`. A scheduled worker creates CSV files, protects against CSV formula injection, encrypts artifacts with AES-256-GCM, writes files under `APP_EXPORT_STORAGE_PATH` with owner-only POSIX permissions where supported, and sets a 24-hour expiry. Jobs are retried up to three times, abandoned processing leases are recovered, and exports over 50,000 rows fail rather than silently truncating. Download through `GET /api/v1/studies/{studyId}/exports/{id}/download`; the requester or study ADMIN must authenticate with REVIEW access. Expired files are purged. This is local encrypted filesystem storage, not a managed object store or multi-region backup. Multi-instance deployments must mount the same protected persistent volume at the same path on every instance.
- SMTP settings: `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, and `APP_MAIL_FROM`. Password-reset messages and EMAIL notifications use this transport. Without SMTP, email delivery is unavailable; in-app notifications remain available.
- Notifications are created at `POST /api/v1/studies/{studyId}/notifications`, listed for the signed-in recipient, and marked read through `POST .../{id}/read`. EMAIL deliveries are retried with bounded exponential backoff; study ADMIN can retry terminal failures.
- Integration endpoints must use HTTPS and an `env:VARIABLE_NAME` secret reference. Activate an endpoint through `PATCH /api/v1/studies/{studyId}/integrations/endpoints/{id}/activate`. Outbound JSON/FHIR_R4 messages are queued through `POST /api/v1/studies/{studyId}/integrations/messages`; the worker uses bearer credentials, an explicit hostname allowlist, public-address checks, bounded HTTP timeouts, idempotency headers and retry handling. Set `APP_INTEGRATION_DELIVERY_ENABLED=true`, `APP_INTEGRATION_ALLOWED_HOSTS` (comma-separated exact hostnames), and the environment variables referenced by endpoint secrets. Outbound HL7_V2/CSV serializers and authenticated inbound message ingestion are not implemented; do not activate those formats for delivery.
- Independent audit checkpoints are disabled unless `APP_AUDIT_CHECKPOINT_URL` and a random `APP_AUDIT_CHECKPOINT_SIGNING_KEY` (at least 32 characters) are configured. The HTTPS sink receives only study ID, chain sequence, event hash and timestamps, signed with HMAC-SHA256. It must persist checkpoints in independently controlled immutable storage, honor `Idempotency-Key`, and return `X-Checkpoint-Receipt`, `X-Checkpoint-Timestamp`, and `X-Checkpoint-Signature`. The receipt signature must be HMAC-SHA256 over `receipt|studyId|chainSequence|eventHash|timestampEpochMillis` using the same shared key. Local receipt rows are append-only and audit verification compares them to the current local chain. A generic webhook is not itself proof of immutability; the sink's retention, key management and access controls are part of the security boundary.
- Scheduled workers use configurable poll intervals: `APP_EXPORT_POLL_MS`, `APP_NOTIFICATION_POLL_MS`, `APP_INTEGRATION_POLL_MS`, `APP_AUDIT_CHECKPOINT_POLL_MS`, and `APP_SECURITY_CLEANUP_MS`.

## Database integrity

Migration V52 normalizes `trial_sites.country_code` to `VARCHAR(2)` to match the JPA model. Migration V53 adds persistent login-throttling buckets. Migration V54 adds persistent access-token revocation. Migration V55 adds composite study-scoped foreign keys across core eCRF submissions, observations, validation results, data queries, amendments and signatures. Migrations V56–V58 extend this protection to RBQM assessments, deviations, randomization, specimens, lab results, visit scheduling, consent, integration endpoints and deviation impact assessments. Migration V59 installs database triggers on study-owned tables: an approved closeout moves the study to `COMPLETED`, and subsequent inserts, updates or deletes of study data are rejected at the database boundary. Closeout checklist/review evidence and audit logs remain writable for traceability. Migration V61 also prevents changing a `COMPLETED` or `ARCHIVED` study back to an open status. Migration V60 enforces approved study-, site- and participant-level data freezes for rows with resolvable study/site/participant context; release removes the restriction. Migration V63 checks both old and new row scope on updates, preventing a record from escaping a freeze by changing its site or participant reference. Migration V71 exempts only the export, integration-delivery and notification queue metadata from freeze/closeout triggers so operational jobs can complete; clinical records remain locked. Freeze requests validate scope ownership and use site-scoped authorization where applicable. Records without a resolvable site/participant relationship are not covered by narrower site/participant freezes; a study-wide freeze covers all study-owned rows. Migration V51 adds composite foreign keys to prevent cross-study references for visit-window assessments, monitoring escalations, CAPA effectiveness checks, site delegations and SDV records. It will fail if existing data contains cross-study relationships; reconcile those records explicitly before deployment. Polymorphic references (for example generic `entity_type`/`entity_id` fields and freeze scope IDs) cannot be protected by ordinary foreign keys and require application-level type-aware validation. Phase-specific relationships still require ongoing review. V51 and V55 fail on existing cross-study links rather than silently preserving them.

## Build, unit tests and migration integration test

```bash
mvn clean verify
```

Unit tests run during the test phase. The Failsafe integration test `DatabaseMigrationIT` starts the application against PostgreSQL and verifies Flyway history, study-scoped constraints, study-wide and site-scoped grant behavior, freeze enforcement (including scope-escape protection), closed-study write locks, authentication/delivery schema, refresh-token reuse detection, append-only audit events and immutable external checkpoint receipts. Set DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET and APP_CRYPTO_KEY before running verify. SMTP and external delivery/checkpoint integrations are optional and disabled unless configured. GitHub Actions supplies a disposable PostgreSQL service for this test.

## Audit trail

The audit table has insert-time per-study hash chaining and database triggers that reject UPDATE and DELETE. This detects tampering but is not independently tamper-proof against a database owner/superuser. Production designs should export signed checkpoints to independently controlled immutable storage and monitor privileged database access.

## Phase documentation and regulatory boundary

See PHASE-1.md through PHASE-50.md. ClinAI is an educational development scaffold, not validated for GxP, 21 CFR Part 11, HIPAA production processing or clinical decision-making. Use synthetic data only.
