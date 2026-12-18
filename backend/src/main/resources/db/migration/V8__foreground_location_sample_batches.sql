CREATE TABLE location_sample (
    id UUID PRIMARY KEY,
    subject_account_id UUID NOT NULL REFERENCES identity_account(id),
    circle_id UUID NOT NULL REFERENCES kinly_circle(id),
    sample_id UUID NOT NULL,
    captured_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    position geography(Point, 4326) NOT NULL,
    accuracy_meters DOUBLE PRECISION NOT NULL CHECK (accuracy_meters >= 0 AND accuracy_meters <= 100000),
    source TEXT NOT NULL CHECK (source IN ('FOREGROUND')),
    schema_version INTEGER NOT NULL CHECK (schema_version = 1),
    grant_version BIGINT NOT NULL CHECK (grant_version >= 0),
    CONSTRAINT location_sample_subject_circle_sample_unique UNIQUE (subject_account_id, circle_id, sample_id)
);

CREATE INDEX location_sample_subject_time_idx ON location_sample(subject_account_id, circle_id, captured_at DESC);
