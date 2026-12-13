# Phase 9 — Clinical Risk and Quality Analytics

## Implemented

Read-only, study-scoped analytics derived from persisted ClinAI records:

- Study overview: sites, participants, enrolled participants and observations.
- Data-quality totals: validation checks, passed/flagged checks and participants with flags.
- Query workload: open, answered, resolved and closed queries plus average age of unresolved queries.
- Medical coding workload: pending, approved, rejected and modified suggestions.
- AI review workload: pending and completed human decisions.
- Site comparison: participant/observation counts, flagged checks and unresolved query counts.
- Validation trends grouped by evaluation date.
- Query aging buckets (0–7, 8–14, 15–30 and over 30 days) and severity breakdown.

All endpoints require study READ access. The dashboard reports descriptive operational metrics only; it does not calculate a validated site-risk score, predict trial outcomes or infer clinical significance.

## Endpoints

- `GET /api/v1/studies/{studyId}/analytics/dashboard`
- `GET /api/v1/studies/{studyId}/analytics/sites`
- `GET /api/v1/studies/{studyId}/analytics/validation-trends?from=2026-01-01&to=2026-01-31`
- `GET /api/v1/studies/{studyId}/analytics/query-aging`

Validation trend dates default to the last 30 days and are limited to a two-year range.

## Notes and limitations

- Metrics are calculated from existing validation, query, coding, AI review, participant, site and observation tables.
- Site comparisons use participant-to-site relationships; query and validation totals are not multiplied by join fan-out.
- No frontend dashboard/chart components are added in this phase; these endpoints provide the backend data contract.
- No site-specific user filtering is implemented by the existing study access service; callers with READ access see study-wide aggregate results.
- Synthetic data only. This development scaffold is not a validated GxP system and must not be used for real patient data or operational clinical decisions.
