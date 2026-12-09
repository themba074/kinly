ALTER TABLE circle_membership
    ADD COLUMN role_updated_at TIMESTAMPTZ;

UPDATE circle_membership SET role_updated_at = joined_at WHERE role_updated_at IS NULL;

ALTER TABLE circle_membership
    ALTER COLUMN role_updated_at SET NOT NULL,
    ALTER COLUMN role_updated_at SET DEFAULT now();

CREATE UNIQUE INDEX circle_membership_one_active_owner_idx
    ON circle_membership(circle_id) WHERE state = 'ACTIVE' AND role = 'OWNER';

CREATE TABLE circle_invitation (
    id UUID PRIMARY KEY,
    circle_id UUID NOT NULL REFERENCES kinly_circle(id),
    inviter_account_id UUID NOT NULL REFERENCES identity_account(id),
    intended_email TEXT NOT NULL,
    secret_hash CHAR(64) NOT NULL UNIQUE,
    creation_request_id UUID NOT NULL,
    acceptance_request_id UUID,
    state TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (state IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED', 'EXPIRED')),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    CONSTRAINT circle_invitation_actor_request_unique
        UNIQUE (circle_id, inviter_account_id, creation_request_id),
    CONSTRAINT circle_invitation_email_not_blank CHECK (length(trim(intended_email)) > 0),
    CONSTRAINT circle_invitation_expiry_after_create CHECK (expires_at > created_at),
    CONSTRAINT circle_invitation_state_time CHECK (
        (state = 'PENDING' AND accepted_at IS NULL AND ended_at IS NULL)
        OR (state = 'ACCEPTED' AND accepted_at IS NOT NULL AND ended_at IS NOT NULL
            AND acceptance_request_id IS NOT NULL)
        OR (state IN ('DECLINED', 'CANCELLED', 'EXPIRED')
            AND accepted_at IS NULL AND ended_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX circle_invitation_one_pending_recipient_idx
    ON circle_invitation(circle_id, intended_email) WHERE state = 'PENDING';
CREATE INDEX circle_invitation_circle_state_idx
    ON circle_invitation(circle_id, state, expires_at);
CREATE INDEX circle_invitation_recipient_state_idx
    ON circle_invitation(intended_email, state, expires_at);

ALTER TABLE audit_entry DROP CONSTRAINT audit_entry_action_check;
ALTER TABLE audit_entry ADD CONSTRAINT audit_entry_action_check CHECK (action IN (
    'CIRCLE_CREATE', 'CIRCLE_LIST', 'CIRCLE_RENAME', 'CIRCLE_LEAVE', 'CIRCLE_DELETE',
    'INVITATION_CREATE', 'INVITATION_LIST', 'INVITATION_REVIEW', 'INVITATION_ACCEPT',
    'INVITATION_DECLINE', 'INVITATION_CANCEL', 'INVITATION_EXPIRE', 'MEMBERSHIP_LIST', 'MEMBERSHIP_REMOVE',
    'MEMBERSHIP_ROLE_CHANGE', 'OWNERSHIP_TRANSFER'
));

ALTER TABLE audit_entry DROP CONSTRAINT audit_entry_target_type_check;
ALTER TABLE audit_entry ADD CONSTRAINT audit_entry_target_type_check CHECK (
    target_type IN ('CIRCLE', 'CIRCLE_MEMBERSHIP', 'CIRCLE_INVITATION')
);
