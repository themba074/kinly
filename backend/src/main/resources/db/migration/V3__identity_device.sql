CREATE TABLE identity_device (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES identity_account(id),
    installation_id TEXT NOT NULL,
    platform TEXT NOT NULL CHECK (platform IN ('ANDROID', 'IOS')),
    app_version TEXT NOT NULL,
    push_token_ref TEXT,
    session_key TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT identity_device_account_installation_unique UNIQUE (account_id, installation_id),
    CONSTRAINT identity_device_session_unique UNIQUE (session_key),
    CONSTRAINT identity_device_installation_not_blank CHECK (length(trim(installation_id)) > 0),
    CONSTRAINT identity_device_app_version_not_blank CHECK (length(trim(app_version)) > 0),
    CONSTRAINT identity_device_session_not_blank CHECK (length(trim(session_key)) > 0)
);

CREATE INDEX identity_device_account_idx ON identity_device(account_id, revoked_at);
