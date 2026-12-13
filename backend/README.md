# ClinAI Backend

Spring Boot 3.4.3 / Java 21 REST API for synthetic clinical-trial data. The backend includes JWT authentication, study-scoped access checks, Flyway-managed PostgreSQL schema, and the phase 1–50 workflows documented in this directory.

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

Optional AI provider configuration:

```bash
export APP_AI_BASE_URL='<OpenAI-compatible-base-url>'
export APP_AI_API_KEY='<secret>'
export APP_AI_MODEL='<model-name>'
export APP_AI_TIMEOUT_SECONDS=30
```

Do not commit secrets or use real patient data. AI provider settings may remain empty when AI-assisted endpoints are not being exercised.

Flyway applies src/main/resources/db/migration/V1__... through V50__... at startup. Hibernate uses ddl-auto: validate; schema/entity mismatches will prevent startup.

## Security model

- POST /api/v1/auth/register and POST /api/v1/auth/login are public.
- Other API routes require a JWT bearer token.
- Passwords are hashed with BCrypt.
- Study-scoped controllers call StudyAccessService for READ / EDIT / REVIEW checks; ADMIN users receive cross-study access.
- Self-registration assigns DATA_MANAGER, but does not itself grant access to a study.
- JWT secret is required through JWT_SECRET; expiration defaults to one hour.

Public registration is currently enabled and no rate limiting, MFA, refresh/revocation flow, password reset or lockout mechanism is established here. Restrict registration and add these controls before any internet-facing deployment. Review each controller for explicit study authorization; the presence of a global authenticated filter alone is not a substitute for per-study authorization.

## Health

- GET /actuator/health

## Phase documentation

See PHASE-1.md through PHASE-50.md. Each phase note describes delivered scope and known limitations. The phase notes are implementation summaries, not test or regulatory-validation evidence.

## Build and test

```bash
mvn clean verify
```

Run against a clean disposable PostgreSQL database to verify Flyway migrations and Hibernate mappings. The repository currently has only a small number of unit tests; add controller, authorization, migration and integration tests before treating the system as production-ready.

## Regulatory and data boundary

ClinAI is an educational development scaffold. It is not validated for GxP, 21 CFR Part 11, HIPAA production processing, or clinical decision-making. Use synthetic data only.
