CREATE TABLE agent_workflow_runs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    workflow_type TEXT NOT NULL CHECK (workflow_type IN ('VALIDATION_REVIEW')),
    entity_type TEXT NOT NULL,
    entity_id UUID NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('RUNNING','WAITING_HUMAN','APPROVED','REJECTED','MODIFIED','NOT_CONFIGURED','FAILED')),
    ai_review_log_id UUID REFERENCES ai_review_logs(id),
    started_by UUID REFERENCES app_users(id),
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    summary_json JSONB NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX idx_agent_workflow_study_status ON agent_workflow_runs(study_id,status,started_at DESC);
CREATE INDEX idx_agent_workflow_entity ON agent_workflow_runs(study_id,entity_type,entity_id,started_at DESC);

CREATE TABLE agent_workflow_steps (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workflow_run_id UUID NOT NULL REFERENCES agent_workflow_runs(id) ON DELETE CASCADE,
    step_number INTEGER NOT NULL CHECK (step_number > 0),
    step_type TEXT NOT NULL CHECK (step_type IN ('LOAD_FINDING','RETRIEVE_PROTOCOL','GENERATE_DRAFT','HUMAN_DECISION')),
    status TEXT NOT NULL CHECK (status IN ('COMPLETED','SKIPPED','FAILED','WAITING')),
    detail_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    UNIQUE(workflow_run_id,step_number)
);
CREATE INDEX idx_agent_steps_run ON agent_workflow_steps(workflow_run_id,step_number);
