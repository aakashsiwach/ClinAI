# Phase 27 — Controlled Data Export Requests

Adds study-scoped export request records, JSON filters, processing lifecycle, storage reference, row count, expiry and failure summary.

API: `/api/v1/studies/{studyId}/exports` — POST/GET `/`, PATCH `/{id}/status` (ADMIN).

This records export jobs only; it does not generate files, redact identifiers, encrypt artifacts or deliver downloads. Implement secure export workers before production use.