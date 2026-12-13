# Phase 10 — Agentic AI Workflow Orchestration

## Implemented

A bounded, auditable workflow for validation-finding review:

1. Load a study-scoped flagged validation result.
2. Retrieve up to five approved protocol chunks.
3. Ask the configured AI provider for a neutral data-clarification draft.
4. Persist the AI review log and each workflow step.
5. Pause for an authorized human reviewer to APPROVE, REJECT or MODIFY.
6. Record the decision in the AI review log, workflow history and audit log.

The workflow does not autonomously change clinical observations, validation results or data queries. It does not diagnose, recommend treatment, or make clinical decisions. No free-running agent loop, tool execution, external action or autonomous clinical action is enabled.

## Endpoints

- `POST /api/v1/studies/{studyId}/agent-workflows/validation-review/{validationResultId}`
- `GET /api/v1/studies/{studyId}/agent-workflows`
- `GET /api/v1/studies/{studyId}/agent-workflows/{runId}`
- `POST /api/v1/studies/{studyId}/agent-workflows/{runId}/decision`

All workflow creation and decisions require study REVIEW access; listing and retrieval require READ access.

## Statuses

- `RUNNING`: workflow is being orchestrated.
- `WAITING_HUMAN`: AI draft is available for review.
- `APPROVED`, `REJECTED`, `MODIFIED`: reviewer completed the workflow.
- `NOT_CONFIGURED`: AI provider is not configured; no draft is generated.
- `FAILED`: provider request failed.

## Configuration and safety

Uses Phase 7 `APP_AI_BASE_URL`, `APP_AI_API_KEY`, `APP_AI_MODEL` and timeout settings. Protocol retrieval includes only chunks marked approved for AI. The workflow stores step details, AI provenance and human decision records.

This is a deterministic orchestration scaffold, not a full LangGraph implementation. It uses existing Spring services and PostgreSQL persistence. Use synthetic data only. Do not send real patient data to an external provider. This is not a validated GxP, 21 CFR Part 11 or production clinical system.
