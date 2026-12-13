# Phase 23 — Eligibility Criteria Assessment

Adds versioned inclusion/exclusion criteria and participant-level MET, NOT_MET, UNKNOWN or NOT_APPLICABLE assessments with rationale and reviewer identity.

API: `/api/v1/studies/{studyId}/eligibility` — POST `/criteria`, POST `/assessments`, GET `/participants/{participantId}`.

The system does not determine eligibility automatically or authorize enrollment. Qualified study staff remain responsible for decisions.