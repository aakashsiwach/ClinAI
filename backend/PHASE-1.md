# Phase 1 — Backend Foundation and Study Domain

## Delivered

- Spring Boot 3.4.3 application targeting Java 21.
- PostgreSQL persistence with Flyway migrations and Hibernate schema validation.
- Initial relational model for users, roles, studies, sites, study-user access, participants, visit definitions and participant visits.
- eCRF definitions/submissions and core clinical observation structures.
- PostgreSQL pgcrypto extension used by generated UUIDs and later integrity features.
- Health endpoint through Spring Boot Actuator.

## Database

Migration: V1__initial_schema.sql.

The initial schema establishes study-scoped relationships. Composite unique keys and foreign keys connect sites, participants, visit definitions, visits and eCRF records to their owning study where defined.

## Runtime configuration

See application.yml. The application expects PostgreSQL connection settings through DB_URL, DB_USERNAME and DB_PASSWORD. Flyway runs from classpath:db/migration; Hibernate uses ddl-auto: validate.

## Boundaries

This phase provides the backend foundation, not a complete CDMS. Authentication and study access controls are introduced in Phase 2; later phases add validation, audit and operational workflows. Use synthetic data only. The schema and application have not been validated for GxP or regulated clinical use.
