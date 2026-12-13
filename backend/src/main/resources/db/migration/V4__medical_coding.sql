CREATE TABLE coding_dictionaries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    code_system TEXT NOT NULL CHECK (code_system IN ('MEDDRA', 'WHO_DRUG')),
    dictionary_version TEXT NOT NULL,
    source_description TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    imported_by UUID REFERENCES app_users(id),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, study_id),
    UNIQUE (study_id, code_system, dictionary_version)
);

CREATE TABLE coding_terms (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL,
    dictionary_id UUID NOT NULL,
    term_code TEXT NOT NULL,
    preferred_term TEXT NOT NULL,
    synonyms TEXT[] NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (dictionary_id, study_id) REFERENCES coding_dictionaries(id, study_id),
    UNIQUE (dictionary_id, term_code),
    UNIQUE (id, study_id)
);
CREATE INDEX idx_coding_terms_dictionary ON coding_terms(dictionary_id, preferred_term);
CREATE INDEX idx_coding_terms_synonyms ON coding_terms USING GIN(synonyms);

CREATE TABLE coding_suggestions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    study_id UUID NOT NULL REFERENCES studies(id),
    participant_id UUID,
    source_type TEXT NOT NULL CHECK (source_type IN ('ADVERSE_EVENT', 'MEDICATION')),
    source_text TEXT NOT NULL,
    code_system TEXT NOT NULL CHECK (code_system IN ('MEDDRA', 'WHO_DRUG')),
    dictionary_id UUID NOT NULL,
    candidate_term_id UUID NOT NULL,
    match_method TEXT NOT NULL CHECK (match_method IN ('EXACT', 'SYNONYM', 'PREFIX', 'CONTAINS')),
    match_score NUMERIC(5,4) NOT NULL CHECK (match_score BETWEEN 0 AND 1),
    decision TEXT NOT NULL DEFAULT 'PENDING' CHECK (decision IN ('PENDING', 'APPROVED', 'REJECTED', 'MODIFIED')),
    decided_term_id UUID,
    decision_reason TEXT,
    created_by UUID REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by UUID REFERENCES app_users(id),
    decided_at TIMESTAMPTZ,
    FOREIGN KEY (participant_id, study_id) REFERENCES participants(id, study_id),
    FOREIGN KEY (dictionary_id, study_id) REFERENCES coding_dictionaries(id, study_id),
    FOREIGN KEY (candidate_term_id, study_id) REFERENCES coding_terms(id, study_id),
    FOREIGN KEY (decided_term_id, study_id) REFERENCES coding_terms(id, study_id)
);
CREATE INDEX idx_coding_suggestions_study_decision ON coding_suggestions(study_id, decision, created_at DESC);
