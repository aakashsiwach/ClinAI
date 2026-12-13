# Phase 13 — Immutable Audit Trail and Regulatory Traceability

## Scope

Phase 13 extends the existing `audit_logs` table with an append-only, per-study SHA-256 hash chain. A PostgreSQL BEFORE INSERT trigger assigns a monotonic sequence, links the new event to the previous event hash, and computes the event hash. Database triggers reject UPDATE and DELETE operations on audit rows.

Because existing application modules already insert into `audit_logs`, the database trigger covers their existing audit writes after migration without requiring every controller to be rewritten.

## Endpoints

Base path: `/api/v1/studies/{studyId}/audit-trail`.

- `GET /` — search audit events with optional `action`, `entityType`, `entityId`, `actorUserId`, `from`, `to`, `limit`, and `offset` filters (READ).
- `GET /verify` — recompute stored hashes and verify sequence continuity and previous-hash links (REVIEW).
- `GET /report` — summarize event counts by action and entity type over an optional time range (REVIEW).

Timestamps use ISO-8601 instants. Search limits are 1–500 rows per page.

## Hash chain behavior

- Sequence numbers are monotonic within each study.
- A transaction-scoped PostgreSQL advisory lock serializes audit writers for a study to avoid concurrent chain forks.
- Each event hash covers event identity, study, actor, action, entity, timestamp, correlation ID, before/after JSON, reason, sequence and previous hash.
- New events are chained automatically regardless of which existing module inserts them.
- UPDATE and DELETE are rejected by database triggers.

## Existing audit rows

Rows created before this migration remain as legacy, unchained events; they are not silently rewritten or assigned fabricated historical hashes. The verification endpoint reports their count separately. Events inserted after V8 are chained.

## Limitations

A hash chain detects row alteration and broken links when verified, but it is not a substitute for independently anchored hashes, immutable/WORM backups, external timestamping, privileged database access controls, monitoring, validated operating procedures, or formal regulatory validation. A database superuser can alter schema/triggers or rewrite the entire chain. The verification endpoint verifies the currently stored chain from its first chained event; it cannot prove that an entire tail of events was not removed by a sufficiently privileged actor.

This is an educational portfolio implementation, not a validated GxP or 21 CFR Part 11 system. Use synthetic data only.
