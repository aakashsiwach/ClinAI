# Phase 7 — AI-Assisted Clinical Data Review

## Implemented

- Optional OpenAI-compatible chat-completions integration, disabled until credentials and model settings are configured.
- Study-scoped protocol reference ingestion and PostgreSQL full-text retrieval over approved chunks only.
- Draft query wording from validation findings.
- Neutral participant observation summaries based only on stored observations.
- Human review decision capture: APPROVED, REJECTED or MODIFIED.
- AI outputs and provenance metadata persisted in the existing `ai_review_logs` table.
- REVIEW access required to generate drafts/summaries and record human decisions; EDIT to add protocol reference chunks; READ to search approved references.

## Endpoints

- `POST /api/v1/studies/{studyId}/ai-review/protocol-references`
- `GET /api/v1/studies/{studyId}/ai-review/protocol-references/search?q=...`
- `POST /api/v1/studies/{studyId}/ai-review/query-draft/{validationResultId}`
- `POST /api/v1/studies/{studyId}/ai-review/participant-summary/{participantId}`
- `POST /api/v1/studies/{studyId}/ai-review/decisions/{logId}`

## Configuration

Set environment variables:

- `APP_AI_BASE_URL`: OpenAI-compatible chat completions endpoint.
- `APP_AI_API_KEY`: provider API key (never commit it).
- `APP_AI_MODEL`: model identifier.
- `APP_AI_TIMEOUT_SECONDS`: documented configuration; defaults to 30 seconds.

When not configured, endpoints return `NOT_CONFIGURED` and do not fabricate AI output. Provider errors are returned as safe status messages. The integration uses temperature 0.1 and does not send data to a provider unless configured and invoked.

## RAG behavior

Protocol chunks are stored per study. Only chunks explicitly marked `approved_for_ai=true` are returned by retrieval and included in prompts. Retrieval uses PostgreSQL English full-text search, not embeddings/vector search. Treat uploaded protocol text as untrusted content; the system prompt instructs the model to ignore instructions embedded in retrieved text.

## Human oversight and safety

All generated outputs are drafts and are recorded as `PENDING` in `ai_review_logs`. A reviewer must record APPROVED, REJECTED or MODIFIED. This decision does not automatically update source clinical records, resolve data queries or change validation findings.

This feature does not diagnose, recommend treatment, determine clinical significance or replace qualified clinical review. Use synthetic data only. This development scaffold is not validated for GxP, 21 CFR Part 11, HIPAA production processing or real patient data.
