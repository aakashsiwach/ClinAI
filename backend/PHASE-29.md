# Phase 29 — Study Tasks and Notifications

Adds assigned study tasks with due dates, priority and status, plus in-app notification records and recipient read state.

API: `/api/v1/studies/{studyId}/tasks` — POST/GET `/`, PATCH `/{id}/status`, GET `/notifications`, PATCH `/notifications/{id}/read`.

Notifications are persisted in-app only; no email, SMS, push delivery, escalation or SLA scheduler.