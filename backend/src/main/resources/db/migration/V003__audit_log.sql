CREATE TABLE audit_log (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid REFERENCES organization,
    actor_id        uuid REFERENCES app_user,
    action          text        NOT NULL,
    entity_type     text        NOT NULL,
    entity_id       uuid,
    request_id      text,
    occurred_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_organization_time ON audit_log (organization_id, occurred_at);

ALTER TABLE audit_log ENABLE ROW LEVEL SECURITY;
CREATE POLICY tenant_read ON audit_log FOR SELECT
    USING (organization_id = current_org_id());
-- Platform events and failed sign-ins belong to no hospital.
CREATE POLICY tenant_append ON audit_log FOR INSERT
    WITH CHECK (organization_id IS NULL OR organization_id = current_org_id());

-- Append-only: the application can neither change nor remove an entry.
GRANT SELECT, INSERT ON audit_log TO ${appRole};
