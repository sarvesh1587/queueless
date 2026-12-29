-- The tenant root. Not under row-level security: sign-in reads it before a tenant is known.
CREATE TABLE organization (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    name       text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 160),
    slug       text        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    status     text        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'SUSPENDED')),
    version    integer     NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE branch (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization,
    name            text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 160),
    code            text        NOT NULL CHECK (code ~ '^[A-Z0-9]{1,10}$'),
    timezone        text        NOT NULL DEFAULT 'Asia/Kolkata',
    address         text,
    active          boolean     NOT NULL DEFAULT true,
    version         integer     NOT NULL DEFAULT 0,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT branch_code_unique UNIQUE (organization_id, code),
    -- Target for composite foreign keys, so a child row cannot point at another tenant's branch.
    CONSTRAINT branch_tenant_key UNIQUE (organization_id, id)
);

-- The tenant is set per transaction by TenantAwareTransactionManager. Unset or empty matches no row.
CREATE FUNCTION current_org_id() RETURNS uuid
    LANGUAGE sql STABLE PARALLEL SAFE
    RETURN nullif(current_setting('app.org_id', true), '')::uuid;

ALTER TABLE branch ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON branch
    USING (organization_id = current_org_id())
    WITH CHECK (organization_id = current_org_id());

GRANT USAGE ON SCHEMA public TO ${appRole};
-- No DELETE: hospitals and branches are deactivated so that history keeps its references.
GRANT SELECT, INSERT, UPDATE ON organization, branch TO ${appRole};
