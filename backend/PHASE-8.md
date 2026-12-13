# Phase 8 — Medical Coding Assistance

## Implemented

- Study-scoped dictionary metadata for MedDRA and WHO Drug code systems.
- Dictionary term ingestion with preferred terms, codes and optional synonyms.
- Candidate matching using transparent deterministic text rules: exact term, exact synonym, prefix and contains.
- Up to five candidate suggestions persisted with match method and heuristic score.
- Human decisions: APPROVED, REJECTED or MODIFIED to another term in the same dictionary.
- Audit events for coding decisions.
- EDIT access is required to register dictionaries and import terms; REVIEW access is required to generate suggestions and decide; READ access is required to list dictionaries and search terms.

## Endpoints

- `POST /api/v1/studies/{studyId}/medical-coding/dictionaries`
- `GET /api/v1/studies/{studyId}/medical-coding/dictionaries`
- `POST /api/v1/studies/{studyId}/medical-coding/dictionaries/{dictionaryId}/terms`
- `GET /api/v1/studies/{studyId}/medical-coding/dictionaries/{dictionaryId}/terms?q=...`
- `POST /api/v1/studies/{studyId}/medical-coding/suggestions`
- `POST /api/v1/studies/{studyId}/medical-coding/suggestions/{suggestionId}/decision`

## Dictionary content and scoring

No MedDRA or WHO Drug dictionary content is bundled. These are licensed terminology products; import only content your organization is authorized to use and keep the dictionary version/source documented. The matching engine is a prototype lexical candidate generator, not an NLP model, validated coding algorithm or clinical recommendation. Its match score is a heuristic ranking signal, not a probability or calibrated confidence.

Example suggestion request:

```json
{
  "dictionaryId": "YOUR_DICTIONARY_UUID",
  "codeSystem": "MEDDRA",
  "sourceType": "ADVERSE_EVENT",
  "sourceText": "headache",
  "participantId": null
}
```

Example decision request:

```json
{
  "decision": "APPROVED",
  "selectedTermId": null,
  "reason": "Verified against the source record and authorized dictionary."
}
```

For MODIFIED, provide a selectedTermId from the same study dictionary. APPROVED accepts the suggested candidate; REJECTED records no selected term.

Use synthetic data only. Do not send patient text to an external AI provider. Human coding review remains mandatory; this scaffold is not validated for GxP, MedDRA/WHO Drug operational compliance, 21 CFR Part 11 or production clinical use.
