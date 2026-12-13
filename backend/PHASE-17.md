# Phase 17 — Adverse Event and Safety Event Management

Adds study-scoped safety-event capture, seriousness criteria, investigator-reported expectedness/causality, outcome tracking, follow-up notes and reviewer decisions.

## API
Base: `/api/v1/studies/{studyId}/safety-events`
- POST/GET `/` — report and filter events (EDIT/READ).
- GET `/{eventId}` — event and follow-up history (READ).
- POST `/{eventId}/follow-ups` — append follow-up information (EDIT).
- POST `/{eventId}/review` — REVIEWED, FOLLOW_UP_REQUIRED or CLOSED (REVIEW).

Serious events require at least one recorded seriousness criterion. Participant/site ownership is checked. Events and follow-ups are audited.

## Limitations
This is a workflow scaffold, not a clinical safety system. It does not determine causality, expectedness, seriousness, reportability, expedited-reporting deadlines or regulatory submissions. All assessments are human-entered. No automatic MedDRA coding, safety database integration or notification delivery. Synthetic data only; not validated GxP/21 CFR Part 11 software.
