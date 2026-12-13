CREATE TABLE protocol_reference_chunks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    document_code TEXT NOT NULL,
    document_title TEXT NOT NULL,
    section_reference TEXT,
    chunk_text TEXT NOT NULL,
    approved_for_ai BOOLEAN NOT NULL DEFAULT FALSE,
    created_by UUID REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_protocol_chunks_study_approved
    ON protocol_reference_chunks(study_id, approved_for_ai, created_at DESC);
CREATE INDEX idx_protocol_chunks_search
    ON protocol_reference_chunks USING GIN (to_tsvector('english', chunk_text));
