CREATE TABLE latest_location (
    subject_account_id UUID NOT NULL REFERENCES identity_account(id),
    circle_id UUID NOT NULL REFERENCES kinly_circle(id),
    sample_id UUID NOT NULL,
    captured_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    position geography(Point, 4326) NOT NULL,
    accuracy_meters DOUBLE PRECISION NOT NULL CHECK (accuracy_meters >= 0 AND accuracy_meters <= 100000),
    source TEXT NOT NULL CHECK (source IN ('FOREGROUND')),
    grant_version BIGINT NOT NULL CHECK (grant_version >= 0),
    PRIMARY KEY (subject_account_id, circle_id),
    UNIQUE (subject_account_id, circle_id, sample_id)
);

CREATE INDEX latest_location_circle_idx ON latest_location(circle_id, captured_at DESC);

ALTER TABLE audit_entry DROP CONSTRAINT audit_entry_action_check;
ALTER TABLE audit_entry ADD CONSTRAINT audit_entry_action_check CHECK (action IN (
    'CIRCLE_CREATE', 'CIRCLE_LIST', 'CIRCLE_RENAME', 'CIRCLE_LEAVE', 'CIRCLE_DELETE',
    'INVITATION_CREATE', 'INVITATION_LIST', 'INVITATION_REVIEW', 'INVITATION_ACCEPT',
    'INVITATION_DECLINE', 'INVITATION_CANCEL', 'INVITATION_EXPIRE', 'MEMBERSHIP_LIST',
    'MEMBERSHIP_REMOVE', 'MEMBERSHIP_ROLE_CHANGE', 'OWNERSHIP_TRANSFER',
    'SHARING_GRANT_VIEW', 'SHARING_GRANT_CHANGE', 'SHARING_GRANT_EXPIRE',
    'LOCATION_UPLOAD', 'LOCATION_READ'
));

ALTER TABLE audit_entry DROP CONSTRAINT audit_entry_target_type_check;
ALTER TABLE audit_entry ADD CONSTRAINT audit_entry_target_type_check CHECK (
    target_type IN ('CIRCLE', 'CIRCLE_MEMBERSHIP', 'CIRCLE_INVITATION', 'SHARING_GRANT', 'LOCATION')
);
