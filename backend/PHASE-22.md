# Phase 22 — Concomitant Medication Capture

Adds participant-linked medication history with verbatim name, dose, route, frequency, dates, ongoing flag, indication and reviewer status.

API: `/api/v1/studies/{studyId}/concomitant-medications` — POST/GET `/`, PATCH `/{id}/status`.

No automated drug coding, interaction checking or medication advice is provided. Use licensed terminology data where applicable; synthetic data only.