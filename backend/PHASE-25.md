# Phase 25 — Study Document Registry

Adds metadata registration for study documents, version, storage reference, optional SHA-256 checksum, effective date and review lifecycle.

API: `/api/v1/studies/{studyId}/documents` — POST/GET `/`, PATCH `/{id}/status`.

Document bytes are not stored by this module; storage references must point to an independently secured repository. No validated eTMF controls or electronic signatures.