CREATE TABLE kinly_circle (
    id UUID PRIMARY KEY,
    owner_account_id UUID NOT NULL REFERENCES identity_account(id),
    creation_request_id UUID NOT NULL,
    name TEXT,
    state TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'DELETED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ,
    CONSTRAINT kinly_circle_owner_request_unique UNIQUE (owner_account_id, creation_request_id),
    CONSTRAINT kinly_circle_active_name CHECK (
        (state = 'ACTIVE' AND name IS NOT NULL AND length(trim(name)) BETWEEN 1 AND 80 AND deleted_at IS NULL)
        OR (state = 'DELETED' AND name IS NULL AND deleted_at IS NOT NULL)
    )
);

CREATE TABLE circle_membership (
    circle_id UUID NOT NULL REFERENCES kinly_circle(id),
    account_id UUID NOT NULL REFERENCES identity_account(id),
    role TEXT NOT NULL CHECK (role IN ('OWNER', 'ADMINISTRATOR', 'MEMBER')),
    state TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'LEFT', 'REMOVED')),
    joined_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ,
    PRIMARY KEY (circle_id, account_id),
    CONSTRAINT circle_membership_state_time CHECK (
        (state = 'ACTIVE' AND ended_at IS NULL)
        OR (state <> 'ACTIVE' AND ended_at IS NOT NULL)
    )
);

CREATE INDEX circle_membership_account_active_idx
    ON circle_membership(account_id, circle_id) WHERE state = 'ACTIVE';

CREATE TABLE audit_entry (
    id UUID PRIMARY KEY,
    actor_account_id UUID NOT NULL REFERENCES identity_account(id),
    action TEXT NOT NULL CHECK (action IN (
        'CIRCLE_CREATE', 'CIRCLE_LIST', 'CIRCLE_RENAME', 'CIRCLE_LEAVE', 'CIRCLE_DELETE'
    )),
    target_type TEXT NOT NULL CHECK (target_type IN ('CIRCLE', 'CIRCLE_MEMBERSHIP')),
    target_id UUID,
    circle_id UUID,
    outcome TEXT NOT NULL CHECK (outcome IN ('SUCCESS', 'DENIED', 'INVALID')),
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX audit_entry_actor_time_idx ON audit_entry(actor_account_id, occurred_at DESC);
CREATE INDEX audit_entry_circle_time_idx ON audit_entry(circle_id, occurred_at DESC)
    WHERE circle_id IS NOT NULL;
