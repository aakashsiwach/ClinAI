# Phase 30 — Study Closeout Workflow

Adds configurable closeout checklist items, completion evidence references, reasoned waivers and reviewer decision records. Approval is blocked while required items remain pending.

API: `/api/v1/studies/{studyId}/closeout` — POST/GET `/checklist`, PATCH `/checklist/{id}`, POST `/review`.

This does not automatically lock the study, archive source records or verify regulatory completeness. Formal sponsor procedures and validation remain necessary.