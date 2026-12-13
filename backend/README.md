# ClinAI Backend

Spring Boot 3 / Java 21 REST API. The first vertical slice implements study creation, listing, retrieval, and update.

## Prerequisites

- Java 21
- Maven 3.9+
- PostgreSQL 15+

## Database migration

Copy the initial schema into Flyway's versioned migration location:

```bash
mkdir -p src/main/resources/db/migration
cp ../infrastructure/database/schema.sql src/main/resources/db/migration/V1__initial_schema.sql
```

Run the API from this directory:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/clinai
export DB_USERNAME=clinai
export DB_PASSWORD=clinai_dev_only
mvn spring-boot:run
```

Flyway applies migrations at startup and Hibernate validates the mapped schema.

## Study endpoints

- `GET /api/v1/studies`
- `GET /api/v1/studies/{id}`
- `POST /api/v1/studies`
- `PUT /api/v1/studies/{id}`
- `GET /actuator/health`

Example create request:

```json
{
  "protocolCode": "CLINAI-DEMO-001",
  "title": "Synthetic Hypertension Study",
  "protocolVersion": "1.0",
  "status": "DRAFT",
  "startDate": "2026-01-01",
  "endDate": "2026-12-31"
}
```

## Important

This initial API is for local synthetic-data development only. Authentication/authorization, study-level access enforcement, request audit interception, integration tests, and production deployment hardening are not yet implemented. Do not expose it publicly or use real patient information.


## Phase 2: Authentication, authorization and participant APIs

- `POST /api/v1/auth/register` — creates a DATA_MANAGER account.
- `POST /api/v1/auth/login` — returns a one-hour JWT by default.
- `GET/POST /api/v1/studies/{studyId}/sites` — list/create sites.
- `GET/POST /api/v1/studies/{studyId}/participants` — list/create pseudonymous participants.
- Protected requests require `Authorization: Bearer <accessToken>`.

Roles seeded by Flyway: ADMIN, DATA_MANAGER, INVESTIGATOR, REVIEWER. New self-registered users receive DATA_MANAGER only. ADMIN role and study grants must be provisioned by a trusted operator; users without a study assignment receive no study access.

Set a local secret before starting:

```bash
export JWT_SECRET=$(openssl rand -base64 32)
```

Registration is open only for local development. Before deployment, add invitation/approval, rate limiting, login throttling, HTTPS, CORS allowlists, secret management, token revocation/refresh, audited role grants, and study-access administration. This code is not a validated GxP system; use synthetic data only.


## Phase 4 — Clinical data validation

See [PHASE-4.md](PHASE-4.md). Endpoints: `POST/GET /api/v1/studies/{studyId}/validation/rules` and `POST /api/v1/studies/{studyId}/validation/evaluate/{observationId}`. Only numeric RANGE rules are currently implemented. Rules require study EDIT access; evaluation requires REVIEW access. Configure study- and lab-approved ranges; these checks are not diagnoses.


## Phase 5 — Clinical anomaly screening

See [PHASE-5.md](PHASE-5.md). Endpoint: `POST /api/v1/studies/{studyId}/anomaly-detection/observations/{observationId}/evaluate`. Requires study REVIEW access. Uses a participant-specific historical baseline, minimum five prior numeric observations, and a robust z-score threshold of 3.5. Results are persisted as pending human review in `ai_review_logs`.


## Phase 6 — Clinical Data Query Management

See [PHASE-6.md](PHASE-6.md) for endpoints, workflow and limitations. Query creation and responses require EDIT access; query viewing requires READ; assignment, resolution and reopening require REVIEW. Query mutations write audit events to `audit_logs`.


## Phase 7 — AI-Assisted Clinical Data Review

See [PHASE-7.md](PHASE-7.md). Optional provider settings: `APP_AI_BASE_URL`, `APP_AI_API_KEY`, `APP_AI_MODEL`, `APP_AI_TIMEOUT_SECONDS`. Protocol text is retrieved only when approved for AI use. AI suggestions are persisted as pending and require an explicit reviewer decision. Never send real patient data to an external provider in this development scaffold.


## Phase 8 — Medical Coding Assistance

See [PHASE-8.md](PHASE-8.md). Register licensed MedDRA / WHO Drug dictionary metadata, import terms and synonyms, generate lexical candidate suggestions, and capture reviewer decisions. EDIT is required for dictionary import; REVIEW for suggestions and decisions; READ for dictionary lookup. No proprietary terminology data is included.


## Phase 9 — Clinical Risk and Quality Analytics

See [PHASE-9.md](PHASE-9.md). Read-only endpoints: `GET /api/v1/studies/{studyId}/analytics/dashboard`, `/sites`, `/validation-trends` and `/query-aging`. All require study READ access. Optional trend dates use ISO format and are limited to two years.


## Phase 10 — Agentic AI Workflow Orchestration

See [PHASE-10.md](PHASE-10.md). Endpoints: `POST /api/v1/studies/{studyId}/agent-workflows/validation-review/{validationResultId}`, `GET /api/v1/studies/{studyId}/agent-workflows`, `GET /api/v1/studies/{studyId}/agent-workflows/{runId}`, and `POST /api/v1/studies/{studyId}/agent-workflows/{runId}/decision`. Creation/decision require REVIEW; listing/detail require READ.


## Phase 11 — eCRF Form Builder and Clinical Data Capture

See [PHASE-11.md](PHASE-11.md). Endpoints are under `/api/v1/studies/{studyId}/ecrf`: form create/list/detail/activation and submission create/list/detail. Form authoring and submission require EDIT; reads require READ. Supports TEXT/NUMBER fields and extracts configured observation codes into `clinical_observations`.


## Phase 12 — Controlled eCRF Amendments and Electronic Signatures

See [PHASE-12.md](PHASE-12.md). Endpoints are under `/api/v1/studies/{studyId}/ecrf/amendments`. EDIT requests an amendment; REVIEW approves/rejects with password re-authentication. Approval creates a new submission version and supersedes derived observations. Migration: `V7__ecrf_amendments_and_signatures.sql`.


## Phase 13 — Immutable Audit Trail and Regulatory Traceability

See [PHASE-13.md](PHASE-13.md). Endpoints: `GET /api/v1/studies/{studyId}/audit-trail`, `GET /api/v1/studies/{studyId}/audit-trail/verify`, and `GET /api/v1/studies/{studyId}/audit-trail/report`. Search requires READ; verification and reports require REVIEW. Flyway migration: `V8__immutable_hash_chained_audit_trail.sql`.
