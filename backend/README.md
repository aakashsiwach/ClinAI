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
