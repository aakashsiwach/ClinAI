# Phase 6 — Clinical Data Query Management

## Delivered

- Study-scoped manual data query creation and filtering.
- Create a data query from a flagged validation result, avoiding a duplicate active query for the same finding.
- Investigator assignment to an active application user.
- Investigator response workflow.
- Reviewer resolve and reopen actions with mandatory reason text.
- Audit log entries for assignment, response, resolution and reopening.
- Participant, visit and validation-result ownership checks.
- Study-level access checks: READ to view, EDIT to create/respond, REVIEW to assign/resolve/reopen.

## Endpoints

- `POST /api/v1/studies/{studyId}/queries`
- `POST /api/v1/studies/{studyId}/queries/from-validation/{validationResultId}`
- `GET /api/v1/studies/{studyId}/queries?status=OPEN&severity=HIGH`
- `GET /api/v1/studies/{studyId}/queries/{queryId}`
- `PATCH /api/v1/studies/{studyId}/queries/{queryId}/assign`
- `POST /api/v1/studies/{studyId}/queries/{queryId}/respond`
- `POST /api/v1/studies/{studyId}/queries/{queryId}/resolve`
- `POST /api/v1/studies/{studyId}/queries/{queryId}/reopen`

## Workflow

`OPEN → ANSWERED → RESOLVED`

A reviewer may reopen a resolved query:

`RESOLVED → OPEN`

Only a reviewer can assign, resolve or reopen. Investigators/editors can submit a response while the query is OPEN or ANSWERED. Closed queries are terminal in this increment.

## Example payloads

Create:

```json
{
  "participantId": "00000000-0000-0000-0000-000000000001",
  "visitId": "00000000-0000-0000-0000-000000000002",
  "validationResultId": null,
  "title": "Confirm laboratory value",
  "description": "Please verify the entered result against the source record.",
  "severity": "HIGH",
  "assignedTo": null
}
```

Respond:

```json
{ "responseText": "The value was checked against the source record and confirmed." }
```

Resolve/reopen:

```json
{ "reason": "Source data reviewed and discrepancy addressed." }
```

## Limitations

- AI-generated query text is not included; query descriptions are grounded in stored validation findings or entered by a user.
- No notification delivery, SLA/escalation engine, electronic signature, immutable audit storage, or query bulk operations.
- Assignment currently verifies that the target account is active; it does not yet enforce site-level assignment scope.
- This is a development scaffold. Use synthetic data only; it is not a validated GxP or production clinical system.
