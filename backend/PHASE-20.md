# Phase 20 — Specimen Collection and Chain of Custody

Adds study-scoped specimen type definitions, participant/visit-linked collection, lifecycle events, location and temperature capture, and a chronological event history.

## API
Base: `/api/v1/studies/{studyId}/specimens`
- POST/GET `/types` — define/list specimen types (EDIT/READ).
- POST/GET `/` — record collection and list specimens (EDIT/READ).
- GET `/{specimenId}` — specimen and event history (READ).
- POST `/{specimenId}/events` — record processing, aliquoting, storage, shipment, receipt, testing, rejection or disposal (EDIT).

Collection validates participant/site and optional visit ownership. Events are retained as separate records and audited.

## Limitations
This is a basic traceability scaffold, not a validated laboratory information management system. It does not implement parent-child aliquot inventory, barcode labels, shipping manifests, courier integration, validated temperature excursions, lab result ingestion, QC acceptance, or electronic signatures. Synthetic data only.
