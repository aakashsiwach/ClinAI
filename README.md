# ClinAI — AI-Powered Clinical Data Management System

ClinAI is a full-stack, AI-assisted Clinical Data Management System (CDMS) for managing synthetic clinical-trial data, automating data-quality checks, suggesting medical coding, and helping clinical data managers review trial information.

> **Project status:** Initial architecture and product scope. This repository is the starting point for implementation; features described below are planned until their code and tests are added.

## Goals

- Provide a structured workflow for clinical study, site, participant, visit, and eCRF data.
- Run configurable edit checks and flag missing, inconsistent, or unusual values.
- Suggest medical terminology mappings from free-text descriptions for qualified human review.
- Retrieve relevant study-protocol passages and answer questions with source references.
- Surface data-quality trends and site-level review priorities.
- Preserve traceable audit records and human approval workflows.

## Proposed architecture

```text
React + TypeScript
        |
        v
Java / Spring Boot ---------------- Python / FastAPI
Core CDMS APIs                     AI services
(studies, sites, users,             (validation, coding suggestions,
visits, eCRFs, audit)                RAG, risk analytics, agents)
        |                                  |
        +------------- RabbitMQ -----------+
                       |
          +------------+-------------+
          |                          |
     PostgreSQL                  AI / RAG
     transactional data          PGVector
          |
     Redis / S3-compatible object storage

LangGraph: agent orchestration
Langfuse / OpenTelemetry: AI and service observability
Docker: local development and deployment
```

## Planned modules

1. **Study and site management** — studies, trial sites, roles, and configuration.
2. **Electronic data capture (EDC)** — pseudonymous participants, visit schedules, eCRFs, and clinical observations.
3. **Data validation** — configurable edit checks, missing-data detection, cross-field consistency checks, and review queries.
4. **Medical coding assistance** — NLP extraction and candidate terminology suggestions for adverse events and medications, with human approval. Use appropriately licensed MedDRA and WHO Drug dictionaries.
5. **Protocol RAG assistant** — ingest approved protocol documents, retrieve relevant passages, and return grounded answers with citations.
6. **Risk and quality analytics** — quality trends, unresolved queries, site-level indicators, and exploratory risk signals.
7. **Governance and audit** — role-based permissions, versioned rules, before/after change history, and traceable AI recommendations and approvals.

## Example workflows

### Clinical data validation

1. A user submits an eCRF or laboratory observation.
2. The core API stores the submitted record and emits a validation event.
3. The validation service checks configured protocol and data-quality rules.
4. Findings are recorded with rule versions and supporting evidence.
5. A clinical data manager reviews and resolves any generated query.

AI-generated flags are decision support, not diagnoses. Clinical decisions and consequential data changes must remain with authorized personnel.

### Protocol question answering

1. An authorized user asks a question about a study protocol.
2. The RAG service retrieves relevant, permitted document passages.
3. The assistant drafts an answer with source references.
4. The system records model/version and retrieval metadata for review.

## Proposed technology stack

| Layer | Technology |
|---|---|
| Frontend | React, TypeScript |
| Core backend | Java 21, Spring Boot |
| AI services | Python, FastAPI |
| Agent orchestration | LangGraph |
| Retrieval | PostgreSQL, PGVector, hybrid search |
| Messaging | RabbitMQ |
| Cache | Redis |
| Document storage | S3-compatible object storage |
| Observability | Langfuse, OpenTelemetry |
| Testing | JUnit, Pytest, Playwright |
| Local deployment | Docker Compose |

These are proposed technologies and can be adjusted as implementation evolves.

## Suggested repository layout

```text
ClinAI/
├── frontend/                 # React and TypeScript application
├── backend/                  # Spring Boot CDMS APIs
├── ai-services/
│   ├── validation-engine/    # Configurable edit checks
│   ├── medical-coding/       # NLP terminology suggestions
│   ├── rag-engine/           # Protocol ingestion and retrieval
│   ├── risk-analytics/       # Data-quality and site indicators
│   └── agents/               # LangGraph workflows
├── infrastructure/           # Docker, database and deployment
├── docs/
│   ├── architecture/
│   ├── data-model/
│   └── api/
└── docker-compose.yml
```

## Implementation roadmap

- [ ] Define domain model, roles, and synthetic study data.
- [ ] Build authentication and study/site management.
- [ ] Implement participant, visit, and eCRF workflows.
- [ ] Add configurable validation rules and query management.
- [ ] Add protocol document ingestion and cited RAG.
- [ ] Add medical coding suggestions with human review.
- [ ] Add risk/quality dashboards and audit history.
- [ ] Add agent workflows, evaluation, monitoring, and deployment tests.

## Security, privacy, and regulatory design

ClinAI is an educational and portfolio project. It should use **synthetic data only** and must not be represented as certified, validated, or ready for regulated clinical use.

The design will consider applicable principles and requirements such as ICH GCP, 21 CFR Part 11, HIPAA, and GDPR where relevant. Compliance requires more than implementing a few technical features: intended-use assessment, formal validation, documented procedures, access controls, audit-trail review, electronic-signature controls where applicable, and operational governance are necessary before real clinical deployment.

Never upload real patient or protected health information to this public repository or to unapproved AI services.

## Development

Implementation instructions will be added as each service and application is introduced. Until then, the architecture and module descriptions above are design intentions, not claims that those features are already implemented.

## License

A license will be selected and added with the first implementation release.


## Phase 4 — Clinical Data Validation

The backend now includes study-scoped configurable numeric RANGE edit checks. See [Phase 4 implementation notes](backend/PHASE-4.md) for endpoints, example requests, test coverage and current limitations. This is a development-only data-quality feature; use synthetic data.


## Phase 5 — Clinical anomaly screening

Added a deterministic participant-baseline anomaly screening endpoint using median/MAD statistics, with pending human-review records in `ai_review_logs`. See [Phase 5 notes](backend/PHASE-5.md). This is statistical screening, not a trained ML or diagnostic model.


## Phase 6 — Clinical Data Query Management

Added study-scoped data queries, query creation from flagged validation findings, investigator assignment/responses, reviewer resolution/reopening, and audit events. See [Phase 6 notes](backend/PHASE-6.md).


## Phase 7 — AI-Assisted Clinical Data Review

Adds optional OpenAI-compatible draft generation, approved protocol reference retrieval, participant observation summaries, and human review decisions. See [Phase 7 notes](backend/PHASE-7.md). AI is disabled until provider settings are configured; all outputs remain pending human review.


## Phase 8 — Medical Coding Assistance

Added a study-scoped MedDRA / WHO Drug dictionary import and candidate coding workflow with transparent lexical matching, pending human decisions and audit events. Dictionary content is not bundled; import only licensed terminology data. See [Phase 8 notes](backend/PHASE-8.md). Match scores are heuristic ranking signals, not calibrated confidence.


## Phase 9 — Clinical Risk and Quality Analytics

Added read-only study analytics APIs for study KPIs, site comparisons, validation trends, unresolved query aging, medical coding workload and AI review workload. See [Phase 9 notes](backend/PHASE-9.md). Metrics are descriptive operational indicators, not a validated clinical or site-risk score.


## Phase 10 — Agentic AI Workflow Orchestration

Added a bounded validation-review workflow: load a flagged finding, retrieve approved protocol references, generate a neutral draft, persist workflow steps and pause for human approval. Decisions are audited; no autonomous clinical data changes or treatment recommendations. See [Phase 10 notes](backend/PHASE-10.md).


## Phase 11 — eCRF Form Builder and Clinical Data Capture

Added versioned study-scoped eCRF form definitions, schema-based submission validation, participant/visit ownership checks, clinical observation extraction, read APIs and audit events. See [Phase 11 notes](backend/PHASE-11.md). This is a synthetic-data development scaffold; amendments, electronic signatures and GxP validation are not implemented.


## Phase 12 — Controlled eCRF Amendments and Electronic Signatures

Added reasoned amendment requests, reviewer approve/reject workflow, password re-authenticated signature metadata, immutable submission version creation, observation supersession and audit events. See [Phase 12 notes](backend/PHASE-12.md). This is an educational scaffold, not a validated 21 CFR Part 11 implementation.


## Phase 13 — Immutable Audit Trail and Regulatory Traceability

Added database-enforced append-only audit rows, per-study SHA-256 hash chaining, paginated audit search, chain verification and event summary reports. Existing pre-migration rows are reported as legacy unchained events. See [Phase 13 notes](backend/PHASE-13.md). This is not a validated GxP/21 CFR Part 11 system.


## Phase 14 — Risk-Based Quality Management Signals

Added configurable site-level operational indicators, point-in-time assessment snapshots and reviewer acknowledgement/action-required notes. These are explainable operational signals, not a validated risk score. See [Phase 14 notes](backend/PHASE-14.md). Synthetic data only.


## Phase 15 — Clinical Trial Monitoring

Added monitoring plans, site monitoring visit scheduling and lifecycle, visit findings, and corrective-action tracking. See [Phase 15 notes](backend/PHASE-15.md). Synthetic-data workflow scaffold; not validated GxP software.


## Phase 16 — Protocol Deviation Management

Added protocol deviation reporting, reviewer impact assessment, corrective/preventive action tracking, and controlled closure. See [Phase 16 notes](backend/PHASE-16.md). Synthetic-data workflow scaffold; not validated GxP software.


## Phase 17 — Adverse Event and Safety Event Management

Added study-scoped safety-event capture, seriousness criteria, investigator-entered expectedness/causality/outcome, follow-up notes and reviewer decisions. This does not determine reportability or regulatory timelines. See [Phase 17 notes](backend/PHASE-17.md).

## Phase 18 — Investigational Product Accountability

Added product and lot registration, receipt/dispense/return/destruction/adjustment ledger transactions, participant linkage and derived site stock balances. This is not a validated pharmacy or IRT system. See [Phase 18 notes](backend/PHASE-18.md).


## Phase 19 — Participant Randomization

Added controlled randomization schemes, preloaded allocation slots, stratified assignment, scheme lifecycle controls and assignment audit records. Allocation sequence generation and IRT validation remain external. See [Phase 19 notes](backend/PHASE-19.md).

## Phase 20 — Specimen Collection and Chain of Custody

Added specimen type setup, participant/visit-linked collection, lifecycle event history, location and temperature capture, and audit events. This is not a validated LIMS. See [Phase 20 notes](backend/PHASE-20.md).


## Phases 31–40 — Study Operations and Governance

- **31 Consent lifecycle:** versioned consent forms and participant consent/withdrawal history. No e-signature implementation.
- **32 Delegation log:** site-scoped staff duty assignments and revocation.
- **33 Source data verification:** SDV outcome tracking and discrepancy recording.
- **34 Data freeze:** controlled freeze request, approval and release tracking; does not technically block writes.
- **35 Training records:** study staff training completion, expiry and verification.
- **36 Risk review actions:** human review and follow-up tracking for operational signals.
- **37 Coding review history:** human coding decisions with terminology/dictionary version provenance.
- **38 Protocol amendment register:** amendment version and reviewer lifecycle.
- **39 Deviation impact assessment:** structured reviewer assessment linked to protocol deviations.
- **40 Study data dictionary:** versioned variable metadata and controlled values.

See `backend/PHASE-31.md` through `backend/PHASE-40.md` for scope and limitations. These are educational workflows using synthetic data, not validated regulated-system functionality.


## Phases 41–50 — Site Operations, Safety and Quality Oversight

- **41 Site activation checklist:** site readiness items, evidence and reasoned waivers.
- **42 Participant screening log:** screening outcomes and rationale.
- **43 Participant discontinuation:** reason/category and follow-up tracking.
- **44 Visit window assessment:** reviewer-recorded actual vs. protocol window outcome.
- **45 Monitoring action escalation:** escalation level, owner, due date and resolution.
- **46 CAPA effectiveness checks:** documented effectiveness criteria, result and evidence.
- **47 Safety reconciliation:** comparison records against external safety source systems.
- **48 Product storage excursions:** lot/site temperature excursion capture and disposition.
- **49 Audit review attestations:** periodic audit-trail review records and exceptions.
- **50 Data quality review batches:** grouped issues with resolution/accepted-risk outcomes.

See backend/PHASE-41.md through backend/PHASE-50.md. Synthetic data only; these workflows are not validated for regulated clinical use.
