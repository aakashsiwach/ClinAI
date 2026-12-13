# Phase 5 — Clinical Data Quality and Anomaly Screening

## Delivered

- Participant-specific numeric baseline screening for a clinical observation code.
- Median and median absolute deviation (MAD) robust statistics.
- Minimum sample guard (5 historical observations) and robust z-score threshold (3.5).
- Explicit statuses: `POTENTIAL_ANOMALY`, `WITHIN_BASELINE`, `INSUFFICIENT_BASELINE`, `NOT_EVALUATED`.
- Persisted review record in the existing `ai_review_logs` table with `human_decision='PENDING'`.
- Study-level REVIEW permission required to evaluate observations.
- Unit tests for outliers, normal values, insufficient history, missing numeric values and constant baselines.

## Endpoint

`POST /api/v1/studies/{studyId}/anomaly-detection/observations/{observationId}/evaluate`

The baseline uses up to 100 earlier numeric observations for the same participant and observation code, excluding the candidate observation.

## Interpretation and safeguards

This is a deterministic statistical screening component, not an ML-trained model, LLM, diagnostic tool or clinical decision system. A potential anomaly is a prompt for qualified human review, not proof of an error or an abnormal clinical result. The threshold and minimum sample count are engineering defaults and require study-specific validation before any research use.

The engine compares a participant only with their own historical observations; it does not yet perform site-level drift, duplicate detection, cross-participant cohort analysis, or automatic data-query creation. No AI-generated explanation is claimed. The persisted review record provides a future human-review and model-governance hook.

Use synthetic data only. This development scaffold is not validated for GxP, 21 CFR Part 11, HIPAA production processing, or real patient data.
