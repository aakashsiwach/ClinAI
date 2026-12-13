# Phase 14 — Risk-Based Quality Management Signals

Adds explainable, study-scoped site quality indicators, retained point-in-time assessment snapshots, and reviewer acknowledgement/action-required notes.

## Indicators and defaults
- `AGED_UNRESOLVED_QUERIES`: OPEN/ANSWERED queries older than 14 days (warning 3, critical 6).
- `HIGH_CRITICAL_UNRESOLVED`: unresolved HIGH/CRITICAL queries (warning 1, critical 3).
- `FLAGGED_VALIDATION_RATE`: flagged validation results / all validation results, percent (warning 10, critical 25).
A value at/above critical is RED; at/above warning is AMBER; otherwise GREEN. Site and study status use the highest indicator/site severity. No opaque weighted score is calculated. Thresholds are configurable per study.

## API
Base: `/api/v1/studies/{studyId}/rbqm`
- GET `/thresholds` (READ); initializes defaults if absent.
- PUT `/thresholds` (EDIT); updates all six thresholds.
- POST `/assessments` (REVIEW); calculates and stores a snapshot.
- GET `/assessments` and GET `/assessments/{id}` (READ).
- POST `/assessments/{id}/reviews` (REVIEW); decision `ACKNOWLEDGED` or `ACTION_REQUIRED`, with note.

Assessment and review events are written to audit_logs and are hash-chained when V8 is installed.

## Limitations
These are operational signals, not validated clinical risk scores or site-performance determinations. Protocol deviations, safety events, monitoring outcomes, source-data verification, visit completion and enrollment targets are not represented because current data structures do not reliably capture them. Validation rates can be unstable with small denominators; evidence includes numerator and denominator. Assessments are point-in-time, not real-time alerts. Authorization is study-level, not site-row-level. Synthetic data only; not validated GxP software or evidence of ICH GCP / 21 CFR Part 11 compliance.