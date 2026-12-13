# Phase 18 — Investigational Product Accountability

Adds study-scoped investigational product cataloguing, lot/expiry metadata, site stock ledger, participant dispensing/return records, destruction and adjustment transactions.

## API
Base: `/api/v1/studies/{studyId}/investigational-products`
- POST/GET `/` — create/list product definitions (EDIT/READ).
- POST `/{productId}/lots` — register a lot (EDIT).
- POST `/transactions` — record RECEIPT, DISPENSE, RETURN, DESTROY or ADJUSTMENT (EDIT).
- GET `/stock?siteId=` — calculate on-hand quantity from the ledger (READ).
- GET `/transactions?siteId=&participantId=` — transaction history (READ).

Every transaction is append-only at the API level and audited. Dispensing and returns require participant/site linkage. Negative stock and returns above a participant's outstanding dispensed quantity are rejected.

## Limitations
This is a basic accountability ledger, not a validated pharmacy/IRT system. It does not implement blinded/randomized kit allocation, temperature excursions, quarantine, expiry blocking, reconciliation sign-off, witnessed destruction, barcode scanning, dispensing schedules or regulatory compliance controls. Corrections should be represented by documented compensating transactions; no update/delete API is provided. Synthetic data only.
