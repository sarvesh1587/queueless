-- Identity tables are global (one login can serve several hospitals) and are read before a tenant is known,
-- so they are not under row-level security. Only the auth module may use them.
CREATE TABLE app_user (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    email           text        NOT NULL CHECK (length(email) <= 254),
    full_name       text        NOT NULL CHECK (length(btrim(full_name)) BETWEEN 2 AND 120),
    phone           text CHECK (phone ~ '^\+[1-9][0-9]{7,14}$'),
    password_hash   text        NOT NULL,
    status          text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    failed_attempts integer     NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until    timestamptz,
    version         integer     NOT NULL DEFAULT 0,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX app_user_email_unique ON app_user (lower(email));

CREATE TABLE role (
    code        text PRIMARY KEY,
    description text NOT NULL
);

CREATE TABLE permission (
    code        text PRIMARY KEY,
    description text NOT NULL
);

CREATE TABLE role_permission (
    role_code       text NOT NULL REFERENCES role,
    permission_code text NOT NULL REFERENCES permission,
    PRIMARY KEY (role_code, permission_code)
);

CREATE TABLE role_assignment (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id         uuid        NOT NULL REFERENCES app_user,
    role_code       text        NOT NULL REFERENCES role,
    organization_id uuid REFERENCES organization,
    branch_id       uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT role_assignment_unique UNIQUE NULLS NOT DISTINCT (user_id, role_code, organization_id, branch_id),
    CONSTRAINT role_assignment_branch_same_tenant
        FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id),
    CONSTRAINT super_admin_has_no_organization CHECK ((role_code = 'SUPER_ADMIN') = (organization_id IS NULL)),
    CONSTRAINT branch_needs_organization CHECK (branch_id IS NULL OR organization_id IS NOT NULL)
);
CREATE INDEX role_assignment_organization ON role_assignment (organization_id);

-- One row per sign-in. Revoking it ends the access token and every refresh token of that sign-in at once.
CREATE TABLE user_session (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id            uuid        NOT NULL REFERENCES app_user,
    role_assignment_id uuid REFERENCES role_assignment ON DELETE SET NULL,
    expires_at         timestamptz NOT NULL,
    revoked_at         timestamptz,
    revoked_reason     text CHECK (revoked_reason IN ('SIGNED_OUT', 'TOKEN_REUSED', 'PASSWORD_RESET', 'ACCOUNT_DISABLED')),
    created_at         timestamptz NOT NULL DEFAULT now(),
    CHECK ((revoked_at IS NULL) = (revoked_reason IS NULL))
);
CREATE INDEX user_session_live ON user_session (user_id) WHERE revoked_at IS NULL;

CREATE TABLE refresh_token (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    session_id uuid        NOT NULL REFERENCES user_session ON DELETE CASCADE,
    token_hash text        NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_token_session ON refresh_token (session_id);

CREATE TABLE password_reset_token (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES app_user,
    token_hash text        NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX password_reset_token_user ON password_reset_token (user_id);

INSERT INTO role (code, description) VALUES
    ('SUPER_ADMIN',    'Runs the platform and activates hospitals'),
    ('HOSPITAL_ADMIN', 'Sets up and oversees one hospital'),
    ('BRANCH_MANAGER', 'Oversees one branch'),
    ('RECEPTIONIST',   'Registers patients and runs the queue'),
    ('DOCTOR',         'Sees the patients in their queue'),
    ('PATIENT',        'Books appointments and follows their own token');

-- Later stages add their permissions together with the endpoints that check them.
INSERT INTO permission (code, description) VALUES
    ('BRANCH_VIEW', 'See branches');

INSERT INTO role_permission (role_code, permission_code) VALUES
    ('HOSPITAL_ADMIN', 'BRANCH_VIEW'),
    ('BRANCH_MANAGER', 'BRANCH_VIEW');

GRANT SELECT ON role, permission, role_permission TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON app_user, user_session, refresh_token, password_reset_token TO ${appRole};
GRANT SELECT, INSERT, DELETE ON role_assignment TO ${appRole};
