# Phase 16 — Protocol Deviation Management

Adds study-scoped deviation reporting, reviewer impact assessment, corrective/preventive action (CAPA) tracking, and controlled closure.

## API
Base: `/api/v1/studies/{studyId}/deviations`
- POST/GET `/` — report and filter deviations (EDIT/READ).
- GET `/{id}` — deviation, actions and review history (READ).
- POST `/{id}/review` — ACCEPT, ACTION_REQUIRED or CLOSE (REVIEW).
- POST `/{id}/actions` — add CORRECTIVE or PREVENTIVE action (REVIEW).
- PATCH `/actions/{actionId}` — progress action OPEN → IN_PROGRESS → COMPLETED → VERIFIED; cancellation is supported before completion (REVIEW).

Participant, site and visit references are validated against the study. A deviation cannot be closed while actions remain unverified or uncancelled. State changes write audit events.

## Limitations
This is a workflow scaffold. It does not automatically determine reportability, assess clinical safety impact, or replace sponsor SOPs, medical review, regulatory timelines, or formal CAPA effectiveness checks. Study-level authorization only. Synthetic data only; not validated GxP or 21 CFR Part 11 software.