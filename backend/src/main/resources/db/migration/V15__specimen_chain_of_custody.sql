-- Phase 20: specimen collection and chain-of-custody event records.
CREATE TABLE specimen_types (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL REFERENCES studies(id),
 type_code TEXT NOT NULL, name TEXT NOT NULL, container_type TEXT,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(study_id,type_code), UNIQUE(id,study_id));
CREATE TABLE specimens (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL,
 specimen_code TEXT NOT NULL, participant_id UUID NOT NULL, site_id UUID NOT NULL, visit_id UUID,
 specimen_type_id UUID NOT NULL, collected_at TIMESTAMPTZ NOT NULL, collected_by UUID NOT NULL REFERENCES app_users(id),
 status TEXT NOT NULL DEFAULT 'COLLECTED' CHECK(status IN ('COLLECTED','PROCESSING','STORED','SHIPPED','RECEIVED','TESTED','DISPOSED','REJECTED')),
 volume NUMERIC(12,3), volume_unit TEXT, notes TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(participant_id,study_id) REFERENCES participants(id,study_id),
 FOREIGN KEY(site_id,study_id) REFERENCES trial_sites(id,study_id),
 FOREIGN KEY(visit_id) REFERENCES participant_visits(id),
 FOREIGN KEY(specimen_type_id,study_id) REFERENCES specimen_types(id,study_id),
 UNIQUE(study_id,specimen_code), UNIQUE(id,study_id));
CREATE TABLE specimen_events (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), study_id UUID NOT NULL, specimen_id UUID NOT NULL,
 event_type TEXT NOT NULL CHECK(event_type IN ('COLLECTED','PROCESSED','ALIQUOTED','STORED','SHIPPED','RECEIVED','TESTED','DISPOSED','REJECTED','LOCATION_CHANGED')),
 event_at TIMESTAMPTZ NOT NULL DEFAULT now(), location TEXT, temperature_c NUMERIC(5,2),
 details TEXT, reference_code TEXT, recorded_by UUID NOT NULL REFERENCES app_users(id),
 FOREIGN KEY(specimen_id,study_id) REFERENCES specimens(id,study_id));
CREATE INDEX idx_specimens_study_status ON specimens(study_id,status,created_at DESC);
CREATE INDEX idx_specimen_events_timeline ON specimen_events(specimen_id,event_at);
