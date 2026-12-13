# Phase 21 — Laboratory Data Management

Adds study-scoped test catalogues, participant/visit-linked numeric or text laboratory results, reference intervals, abnormal flags and reviewer status.

API: `/api/v1/studies/{studyId}/laboratory` — POST `/tests`, POST/GET `/results`, PATCH `/results/{id}/review`.

This does not interpret clinical significance or replace central-lab validation, units harmonization or medical review. Synthetic data only.