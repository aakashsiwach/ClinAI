# Phase 15 — Clinical Trial Monitoring

Adds study-scoped monitoring plans, site monitoring visit scheduling and lifecycle, visit findings, and corrective-action tracking.

## Workflow
1. Create a versioned monitoring plan with approach ON_SITE, REMOTE, CENTRALIZED, or HYBRID.
2. Schedule a site visit with type SITE_INITIATION, INTERIM, CLOSE_OUT, FOR_CAUSE, or REMOTE_REVIEW.
3. Progress visit through PLANNED → CONFIRMED → IN_PROGRESS → COMPLETED; cancellation is allowed before completion.
4. Record categorized/severity-rated findings during an in-progress or completed visit.
5. Create corrective actions, assign owners and due dates, then move OPEN → IN_PROGRESS → COMPLETED → VERIFIED. Cancellation is supported before completion.

## API
Base: `/api/v1/studies/{studyId}/monitoring`
- POST/GET `/plans` (EDIT/READ)
- POST/GET `/visits` (EDIT/READ); GET `/visits/{visitId}`
- PATCH `/visits/{visitId}/status` (REVIEW)
- POST/GET `/visits/{visitId}/findings` (REVIEW/READ)
- POST `/findings/{findingId}/actions` (REVIEW)
- PATCH `/actions/{actionId}` (REVIEW)

All state-changing operations write audit events, hash-chained by the Phase 13 database trigger when V8 is installed.

## Limitations
This is a workflow scaffold, not a validated monitoring system. It does not implement risk-adaptive monitoring algorithms, source-data verification, document/evidence file storage, monitor qualification, travel planning, automated reminders, or regulatory submission. Authorization is study-level, not site-level. Synthetic data only; not validated GxP or 21 CFR Part 11 software.