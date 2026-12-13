# Phase 24 — Visit Schedule Change Control

Adds controlled rescheduling of scheduled participant visits, requiring a reason and preserving previous/new dates with actor and timestamp.

API: `/api/v1/studies/{studyId}/visit-schedule` — POST `/{visitId}/reschedule`, GET `/{visitId}/history`.

Only visits still in SCHEDULED status can be rescheduled through this endpoint. It does not calculate protocol visit windows or issue reminders.