-- An address counts as confirmed once its owner has followed a link we sent there.
ALTER TABLE app_user ADD COLUMN email_verified_at timestamptz;

-- People who used an emailed link have proved it already. Staff were added by their hospital, which knows them.
UPDATE app_user u SET email_verified_at = now()
WHERE EXISTS (SELECT 1 FROM password_reset_token t WHERE t.user_id = u.id AND t.used_at IS NOT NULL)
   OR EXISTS (SELECT 1 FROM role_assignment a WHERE a.user_id = u.id AND a.role_code <> 'PATIENT');

CREATE TABLE email_verification_token (
    token_hash text PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES app_user,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX email_verification_token_user ON email_verification_token (user_id);

-- The secret has to be readable to check a code, so it is encrypted instead of hashed.
CREATE TABLE two_factor (
    user_id        uuid PRIMARY KEY REFERENCES app_user,
    secret         text        NOT NULL,
    -- Empty until the person has typed a first code, so a half-finished setup never locks anyone out.
    confirmed_at   timestamptz,
    -- The time step of the last accepted code. An equal or older one is refused, so a code works once.
    last_used_step bigint      NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE two_factor_recovery_code (
    user_id   uuid NOT NULL REFERENCES two_factor ON DELETE CASCADE,
    code_hash text NOT NULL,
    PRIMARY KEY (user_id, code_hash)
);

GRANT SELECT, INSERT, UPDATE, DELETE ON email_verification_token, two_factor TO ${appRole};
GRANT SELECT, INSERT, DELETE ON two_factor_recovery_code TO ${appRole};

-- Carries the trace of the request that caused the event over the time the event waits here.
ALTER TABLE outbox_event ADD COLUMN traceparent text;
