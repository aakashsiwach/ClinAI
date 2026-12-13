# Phase 3 — Approved Protocol Reference Storage and Retrieval

## Delivered

- Study-scoped protocol text chunks stored in PostgreSQL.
- Metadata for document code, document title and section reference.
- approved_for_ai control to keep unapproved content out of retrieval.
- Full-text search index using PostgreSQL English text search.
- API to add protocol reference chunks and search approved references.
- Study access checks: adding unapproved references requires EDIT; marking a reference approved for AI requires REVIEW; searching requires READ.

## Database

Migration: V3__protocol_reference_chunks.sql.

Table: protocol_reference_chunks, indexed by study/approval/time and by a GIN full-text search vector.

## Endpoints

- POST /api/v1/studies/{studyId}/ai-review/protocol-references
- GET /api/v1/studies/{studyId}/ai-review/protocol-references/search?q=...

The retrieval service searches only within the supplied study and only returns records where approved_for_ai=true. Result count is bounded (maximum 8).

## Limitations

- Retrieval is PostgreSQL full-text search, not vector/embedding search or hybrid BM25+dense retrieval.
- The current endpoint stores text chunks; document upload, parsing, OCR, chunking pipelines, source-file lifecycle and automated approval workflows are not established by this phase.
- Search ranking is a database relevance score, not a calibrated confidence value.
- Protocol content and AI use require authorized review. Use synthetic or appropriately approved non-sensitive content only.
