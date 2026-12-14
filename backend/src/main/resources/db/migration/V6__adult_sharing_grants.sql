CREATE TABLE sharing_grant (
    id UUID PRIMARY KEY,
    subject_account_id UUID NOT NULL REFERENCES identity_account(id),
    circle_id UUID NOT NULL REFERENCES kinly_circle(id),
    purpose TEXT NOT NULL DEFAULT 'LIVE_LOCATION' CHECK (purpose = 'LIVE_LOCATION'),
    state TEXT NOT NULL CHECK (state IN ('PAUSED', 'ACTIVE')),
    precision TEXT CHECK (precision IN ('APPROXIMATE', 'PRECISE')),
    expires_at TIMESTAMPTZ,
    expiry_timezone TEXT,
    version BIGINT NOT NULL CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT sharing_grant_subject_circle_unique UNIQUE (subject_account_id, circle_id),
    CONSTRAINT sharing_grant_value_combination_check CHECK (
        (state = 'PAUSED' AND precision IS NULL AND expires_at IS NULL
            AND expiry_timezone IS NULL)
        OR (state = 'ACTIVE' AND precision IS NOT NULL
            AND ((expires_at IS NULL AND expiry_timezone IS NULL)
                OR (expires_at IS NOT NULL AND expiry_timezone IS NOT NULL)))
    )
);

CREATE INDEX sharing_grant_circle_subject_idx
    ON sharing_grant(circle_id, subject_account_id);

CREATE TABLE sharing_grant_audience (
    grant_id UUID NOT NULL REFERENCES sharing_grant(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES identity_account(id),
    included_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (grant_id, account_id)
);

CREATE TABLE sharing_grant_change (
    id UUID PRIMARY KEY,
    grant_id UUID NOT NULL REFERENCES sharing_grant(id),
    subject_account_id UUID NOT NULL REFERENCES identity_account(id),
    circle_id UUID NOT NULL REFERENCES kinly_circle(id),
    request_id UUID NOT NULL,
    expected_version BIGINT NOT NULL CHECK (expected_version >= 0),
    resulting_version BIGINT NOT NULL CHECK (resulting_version > 0),
    state TEXT NOT NULL CHECK (state IN ('PAUSED', 'ACTIVE')),
    precision TEXT CHECK (precision IN ('APPROXIMATE', 'PRECISE')),
    expires_at TIMESTAMPTZ,
    expiry_timezone TEXT,
    audience_refreshed BOOLEAN NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT sharing_grant_change_request_unique
        UNIQUE (subject_account_id, circle_id, request_id),
    CONSTRAINT sharing_grant_change_value_combination_check CHECK (
        (state = 'PAUSED' AND precision IS NULL AND expires_at IS NULL
            AND expiry_timezone IS NULL)
        OR (state = 'ACTIVE' AND precision IS NOT NULL
            AND ((expires_at IS NULL AND expiry_timezone IS NULL)
                OR (expires_at IS NOT NULL AND expiry_timezone IS NOT NULL)))
    )
);

CREATE TABLE sharing_grant_change_audience (
    change_id UUID NOT NULL REFERENCES sharing_grant_change(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES identity_account(id),
    PRIMARY KEY (change_id, account_id)
);

ALTER TABLE audit_entry DROP CONSTRAINT audit_entry_action_check;
ALTER TABLE audit_entry ADD CONSTRAINT audit_entry_action_check CHECK (action IN (
    'CIRCLE_CREATE', 'CIRCLE_LIST', 'CIRCLE_RENAME', 'CIRCLE_LEAVE', 'CIRCLE_DELETE',
    'INVITATION_CREATE', 'INVITATION_LIST', 'INVITATION_REVIEW', 'INVITATION_ACCEPT',
    'INVITATION_DECLINE', 'INVITATION_CANCEL', 'INVITATION_EXPIRE', 'MEMBERSHIP_LIST',
    'MEMBERSHIP_REMOVE', 'MEMBERSHIP_ROLE_CHANGE', 'OWNERSHIP_TRANSFER',
    'SHARING_GRANT_VIEW', 'SHARING_GRANT_CHANGE', 'SHARING_GRANT_EXPIRE'
));

ALTER TABLE audit_entry DROP CONSTRAINT audit_entry_target_type_check;
ALTER TABLE audit_entry ADD CONSTRAINT audit_entry_target_type_check CHECK (
    target_type IN ('CIRCLE', 'CIRCLE_MEMBERSHIP', 'CIRCLE_INVITATION', 'SHARING_GRANT')
);
