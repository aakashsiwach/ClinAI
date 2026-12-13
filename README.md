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


## Phase 21 — Laboratory Data Management

Added laboratory test definitions, participant-linked results, reference intervals, abnormal flags and reviewer status. See [Phase 21 notes](backend/PHASE-21.md).

## Phase 22 — Concomitant Medication Capture

Added participant medication histories, dosing metadata and reviewer status. No automated interaction or clinical advice is provided. See [Phase 22 notes](backend/PHASE-22.md).

## Phase 23 — Eligibility Criteria Assessment

Added versioned inclusion/exclusion criteria and reasoned participant-level assessments. Eligibility decisions remain with qualified staff. See [Phase 23 notes](backend/PHASE-23.md).

## Phase 24 — Visit Schedule Change Control

Added reasoned visit rescheduling with prior-date history and audit events. See [Phase 24 notes](backend/PHASE-24.md).

## Phase 25 — Study Document Registry

Added versioned study-document metadata, storage references, checksums and review status. Document bytes remain in external secured storage. See [Phase 25 notes](backend/PHASE-25.md).

## Phase 26 — ePRO Questionnaire Capture

Added versioned questionnaire definitions, activation and participant response capture. See [Phase 26 notes](backend/PHASE-26.md).

## Phase 27 — Controlled Data Export Requests

Added export request records, processing status, artifact references, expiry and failure metadata. File generation/redaction is not yet implemented. See [Phase 27 notes](backend/PHASE-27.md).

## Phase 28 — External Integration Registry

Added FHIR R4, HL7 v2, CSV and JSON endpoint metadata and integration message tracking. No external message delivery is implemented. See [Phase 28 notes](backend/PHASE-28.md).

## Phase 29 — Study Tasks and Notifications

Added assigned study tasks and persisted in-app notifications with read state. No outbound delivery scheduler is included. See [Phase 29 notes](backend/PHASE-29.md).

## Phase 30 — Study Closeout Workflow

Added closeout checklist, evidence references, reasoned waivers and reviewer approval gating. See [Phase 30 notes](backend/PHASE-30.md).
