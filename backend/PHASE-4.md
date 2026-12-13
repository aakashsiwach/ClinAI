# Phase 4 — Clinical Data Validation Engine

Phase 4 adds configurable, study-scoped edit checks for numeric clinical observations.

## Delivered in this increment

- Create and list version-1 validation rules.
- Support RANGE rules with optional minimum/maximum bounds.
- Evaluate matching rules against an existing clinical observation.
- Persist PASSED/FLAGGED outcomes in `validation_results`.
- Require study-level EDIT permission to configure rules and REVIEW permission to run evaluations.
- Unit tests for in-range, out-of-range, missing-value and unsupported-rule behavior.

## Endpoints

- `POST /api/v1/studies/{studyId}/validation/rules`
- `GET /api/v1/studies/{studyId}/validation/rules`
- `POST /api/v1/studies/{studyId}/validation/evaluate/{observationId}`

Example rule:

```json
{
  "ruleCode": "HGB_RANGE",
  "name": "Hemoglobin range check",
  "description": "Flag values outside the study-configured review range.",
  "ruleType": "RANGE",
  "observationCode": "HEMOGLOBIN",
  "minimum": 10.0,
  "maximum": 18.0,
  "severity": "HIGH"
}
```

This is a configurable data-quality check, not a clinical reference range or diagnostic rule. Values must be configured and approved for the specific study, lab, units and population.

## Limitations / next increment

- Only numeric RANGE checks are supported. Missing-field, cross-field, date-window and duplicate checks remain future work.
- Rule versioning is currently inserted at version 1; editing/version promotion is not yet exposed.
- Automatic data-query creation, batch evaluation, asynchronous processing and audit-event integration remain pending.
- This is a development feature only. Use synthetic data; do not use it for clinical decisions or regulated production use.
