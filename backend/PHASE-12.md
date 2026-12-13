# Phase 12 — Controlled eCRF Amendments and Electronic Signatures

## Scope

Phase 12 adds a controlled correction workflow for submitted eCRF records. Original submissions remain unchanged. A reviewer-approved amendment creates a new submission version, supersedes the prior derived observations, and records author/reviewer electronic-signature metadata.

## Endpoints

All endpoints are under `/api/v1/studies/{studyId}/ecrf/amendments`.

- `POST /` — request an amendment (EDIT).
- `GET /` — list amendments; optional `status` and `submissionId` filters (READ).
- `GET /{amendmentId}` — get amendment details including proposed data (READ).
- `POST /{amendmentId}/decision` — approve or reject (REVIEW).
- `GET /{amendmentId}/signatures` — list signature metadata (READ).

## Amendment request

The request includes `submissionId`, the complete replacement `proposedData`, a mandatory reason, and the authenticated user's current password for re-authentication. Proposed data is validated against the original form schema, including required fields, data types, allowed keys and configured numeric ranges.

## Reviewer decision

The decision is `APPROVE` or `REJECT`, with a mandatory reason and password re-authentication. The requester cannot decide their own amendment. A reviewer decision is allowed only while the amendment is PENDING.

On approval:
1. A new eCRF submission row is created with the next version number and the corrected complete data payload.
2. New clinical observations are extracted from that approved payload.
3. Existing observations derived from the original submission are marked superseded and linked to the replacement submission.
4. The original submission and its data remain unchanged.

On rejection, no replacement submission or observation is created.

## Electronic signature record

The system records signer user ID, timestamp, signature meaning, meaning statement, authentication method and SHA-256 hash of the signed payload. Passwords are checked against the stored BCrypt hash and are never persisted in the signature record. Signature meanings include AUTHORSHIP, REVIEW_APPROVAL and REVIEW_REJECTION.

## Migration

Flyway migration `V7__ecrf_amendments_and_signatures.sql` adds amendment/signature tables and observation supersession metadata. Run migrations in a disposable local database before exercising the API.

## Limitations and regulatory warning

This is an educational implementation, not a compliant or validated 21 CFR Part 11 electronic-signature system. Password re-authentication plus a database record/hash does not by itself establish regulatory compliance. Production use would require validated identity controls, secure credential handling, signature manifestation and linkage, tamper-evident/immutable audit controls, access governance, time synchronization, operational procedures, formal validation and independent regulatory assessment. Use HTTPS and synthetic data only. Do not send real patient information.
