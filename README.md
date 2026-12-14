# ClinAI — Clinical Data Management System

ClinAI is an educational, AI-assisted Clinical Data Management System (CDMS) backend for **synthetic clinical-trial data**. The repository currently contains a Spring Boot 3 / Java 21 API, PostgreSQL schema and Flyway migrations, authentication and study-level access controls, eCRF and clinical-data workflows, quality review, audit-trail functions, and operational study modules.

> **Status:** Phases 1–50 have implementation code and phase notes in the backend. This is a development scaffold—not a validated GxP, 21 CFR Part 11, HIPAA production, or clinical-use system. Do not use real patient data.

## Implemented backend scope

- Study, site, participant, visit and eCRF management.
- JWT authentication, TOTP MFA, one-time email password reset, BCrypt password hashing, single-use refresh-token rotation, roles and study/site-level permissions.
- Clinical observations, numeric validation, anomaly screening and data queries.
- AI-assisted protocol-grounded review with human decisions; AI provider integration is optional.
- Medical coding dictionary metadata/import and reviewer decisions (licensed terminology content is not bundled).
- Analytics, RBQM operational signals, monitoring, deviations and CAPA.
- Safety-event capture, investigational product accountability, randomization workflow and specimen chain of custody.
- Laboratory data, concomitant medications, eligibility, visit scheduling, study documents and ePRO.
- Encrypted CSV export generation with authenticated expiring downloads; queued outbound JSON/FHIR integration delivery with retries.
- In-app and SMTP email notification delivery with retry handling; signed external audit-chain checkpoints and append-only local receipts.
- Tasks/notifications and study closeout with database-enforced closure locks.
- Consent, delegation, SDV, enforced study/site/participant data freezes, training, risk review, coding review, protocol amendments, deviation impact assessments and data dictionary.
- Site activation, screening, discontinuation, visit-window review, monitoring escalation, CAPA effectiveness, safety reconciliation, storage excursions, audit review attestations and data-quality review batches.

See [backend/README.md](backend/README.md) for setup and [backend/PHASE-1.md](backend/PHASE-1.md) through [backend/PHASE-50.md](backend/PHASE-50.md) for scope and limitations.

## Technology

- Java 21, Spring Boot 3.4.3, Spring Security, Spring Data JPA and JDBC
- PostgreSQL, Flyway and PostgreSQL full-text search
- Maven and Docker

The repository's current backend does not itself establish that the originally proposed React frontend, Python/FastAPI AI services, RabbitMQ, Redis, PGVector, LangGraph, Langfuse or S3 services are implemented or deployed. Treat those as future architecture options unless their code is added.

## Quick start

Requirements: Java 21, Maven 3.9+, PostgreSQL 15+.

From backend/, configure DB_URL, DB_USERNAME, DB_PASSWORD, a unique Base64 256-bit JWT_SECRET and a separate Base64 256-bit APP_CRYPTO_KEY, then run:

```bash
mvn spring-boot:run
```

Flyway applies migrations from src/main/resources/db/migration; Hibernate validates the schema. See [backend/README.md](backend/README.md) for details.

## Verification status

The repository contains unit tests for selected validation and anomaly-screening logic. GitHub Actions runs `mvn clean verify` on Java 21 with PostgreSQL 16. The pipeline includes selected unit tests and a PostgreSQL integration test that applies Flyway migrations and verifies study-scoped foreign keys, study/site grant behavior, approved freeze enforcement, closed-study write locks, authentication/refresh-token tables, refresh-token reuse detection, and append-only audit/checkpoint receipts. This is not exhaustive controller, security, performance or regulatory validation; run additional environment-specific verification before relying on changes.

## Safety and regulatory boundary

AI outputs and quality signals are decision-support artifacts, not diagnoses or autonomous clinical decisions. Regulatory compliance requires intended-use definition, validated software and infrastructure, documented procedures, access governance, audit-trail controls, electronic-signature controls where applicable, and operational oversight. This repository does not claim those validations or certifications.

## License

No license file is currently present. Until a license is added, do not assume the repository grants permission to reuse, distribute or modify its contents.
