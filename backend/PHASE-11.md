# Phase 11 — eCRF Form Builder and Clinical Data Capture

## Scope

This phase adds a study-scoped eCRF API using the existing V1 tables. Forms are versioned by study and form code; submissions are validated against the selected form version and converted into clinical observations when a field declares an observation code.

## Endpoints

- `POST /api/v1/studies/{studyId}/ecrf/forms` — create a new form version (EDIT).
- `GET /api/v1/studies/{studyId}/ecrf/forms` — list form versions (READ).
- `GET /api/v1/studies/{studyId}/ecrf/forms/{formId}` — get a form version (READ).
- `PATCH /api/v1/studies/{studyId}/ecrf/forms/{formId}/activation` — activate/deactivate a version (EDIT).
- `POST /api/v1/studies/{studyId}/ecrf/submissions` — validate and submit a form (EDIT).
- `GET /api/v1/studies/{studyId}/ecrf/submissions` — list submissions, optionally filtered by participantId/visitId (READ).
- `GET /api/v1/studies/{studyId}/ecrf/submissions/{submissionId}` — retrieve submission data (READ).

## Form schema

`schema` is a JSON object with a `fields` array. Supported field types are TEXT and NUMBER. Each field requires a unique `key`, a `label`, and a supported `type`; `required` defaults to false. Optional `observationCode`, `unit`, `referenceRangeLow`, and `referenceRangeHigh` configure observation extraction and basic numeric range validation.

Example:

```json
{
  "formCode": "VITALS",
  "name": "Vital Signs",
  "schema": {
    "fields": [
      {"key":"systolic","label":"Systolic blood pressure","type":"NUMBER","required":true,
       "observationCode":"SYS_BP","unit":"mmHg","referenceRangeLow":60,"referenceRangeHigh":250},
      {"key":"symptoms","label":"Symptoms","type":"TEXT","required":false,
       "observationCode":"SYMPTOMS"}
    ]
  }
}
```

Example submission:

```json
{
  "participantId": "PARTICIPANT_UUID",
  "visitId": "VISIT_UUID",
  "formDefinitionId": "FORM_VERSION_UUID",
  "data": {"systolic": 120, "symptoms": "No symptoms reported"}
}
```

## Behavior and safeguards

- Form versions are immutable definitions; creating a form with an existing formCode creates the next version.
- Submission verifies that participant, visit and study match, and that the form version belongs to the study and is active.
- Unknown fields, missing required fields, type mismatches and configured numeric range violations are rejected.
- A successful submission is stored as an eCRF submission and creates one clinical observation per non-null field with an observationCode.
- Submission data is append-only through this API; corrections/amendments, signatures and approval workflows are not yet implemented.
- Form creation, activation changes and submissions write audit events.
- READ/EDIT access uses the existing study-level authorization service; site-level data scoping is not implemented.

## Limitations

This is a portfolio/development scaffold, not a validated EDC or GxP electronic-record system. It does not implement electronic signatures, certified audit-trail controls, field-level conditional logic, repeating groups, calculated fields, visit scheduling, data amendments, query auto-generation, export, or regulatory validation. Use synthetic data only; do not submit PHI.
