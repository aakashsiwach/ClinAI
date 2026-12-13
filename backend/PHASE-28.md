# Phase 28 — External Integration Registry

Adds study-scoped endpoint metadata for FHIR R4, HL7 v2, CSV and JSON integrations, plus message direction/status, correlation ID and payload hash records.

API: `/api/v1/studies/{studyId}/integrations` — POST/GET `/endpoints`, POST/GET `/messages`.

No network delivery, parsing, schema validation, retry queue, secret retrieval or PHI transfer safeguards are implemented. Endpoint credentials are references only.