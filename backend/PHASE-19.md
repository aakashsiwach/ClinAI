# Phase 19 — Participant Randomization

Adds study-scoped randomization schemes, preloaded allocation slots, stratification keys, controlled activation/pausing/closure, and reviewer-triggered participant assignment.

## API
Base: `/api/v1/studies/{studyId}/randomization`
- POST/GET `/schemes` — create/list schemes (ADMIN/READ).
- POST `/schemes/{schemeId}/allocations` — preload sequence and allocation codes while DRAFT (ADMIN).
- PATCH `/schemes/{schemeId}/status` — DRAFT → ACTIVE → PAUSED/ CLOSED (ADMIN).
- POST `/schemes/{schemeId}/assign` — assign next available slot for a stratum (REVIEW).
- GET `/schemes/{schemeId}/assignments` — allocation audit metadata (ADMIN).

Assignments lock the next slot transactionally and are not editable through the API.

## Limitations
This is not a validated randomization/IRT service. Allocation schedules are manually prepared and loaded; the application does not generate or statistically validate random sequences, enforce emergency unblinding, support blinded role-specific display, or independently verify allocation concealment. Only synthetic trial data should be used.
