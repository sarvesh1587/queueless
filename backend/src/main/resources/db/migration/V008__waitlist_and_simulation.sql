CREATE TABLE waitlist_entry (
    id                   uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id      uuid        NOT NULL,
    patient_id           uuid        NOT NULL,
    department_id        uuid        NOT NULL,
    -- Empty means any doctor of the department.
    doctor_id            uuid,
    consultation_type_id uuid        NOT NULL,
    date_from            date        NOT NULL,
    date_to              date        NOT NULL,
    status               text        NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'FULFILLED', 'CANCELLED', 'EXPIRED')),
    version              integer     NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CHECK (date_to >= date_from),
    CONSTRAINT waitlist_entry_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, patient_id) REFERENCES patient (organization_id, id),
    FOREIGN KEY (organization_id, department_id) REFERENCES department (organization_id, id),
    FOREIGN KEY (organization_id, doctor_id) REFERENCES doctor (organization_id, id),
    FOREIGN KEY (organization_id, consultation_type_id) REFERENCES consultation_type (organization_id, id)
);
CREATE UNIQUE INDEX waitlist_entry_once ON waitlist_entry (patient_id, department_id) WHERE status = 'ACTIVE';
CREATE INDEX waitlist_entry_line ON waitlist_entry (organization_id, department_id, created_at) WHERE status = 'ACTIVE';

-- Each slot held for someone. An entry is never offered the same time twice.
CREATE TABLE waitlist_offer (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    entry_id        uuid        NOT NULL,
    appointment_id  uuid        NOT NULL UNIQUE,
    outcome         text        NOT NULL DEFAULT 'OPEN' CHECK (outcome IN ('OPEN', 'ACCEPTED', 'DECLINED', 'EXPIRED')),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, entry_id) REFERENCES waitlist_entry (organization_id, id),
    FOREIGN KEY (organization_id, appointment_id) REFERENCES appointment (organization_id, id)
);
CREATE UNIQUE INDEX waitlist_offer_one_open ON waitlist_offer (entry_id) WHERE outcome = 'OPEN';

CREATE TABLE simulation_run (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    branch_id       uuid        NOT NULL,
    queue_id        uuid        NOT NULL,
    created_by      uuid        NOT NULL REFERENCES app_user,
    input           jsonb       NOT NULL,
    result          jsonb       NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id),
    FOREIGN KEY (organization_id, queue_id) REFERENCES queue (organization_id, id)
);
CREATE INDEX simulation_run_recent ON simulation_run (organization_id, created_at DESC);

SELECT isolate_tenant(t::regclass) FROM unnest(ARRAY ['waitlist_entry', 'waitlist_offer', 'simulation_run']) t;

GRANT SELECT, INSERT, UPDATE ON waitlist_entry, waitlist_offer TO ${appRole};
GRANT SELECT, INSERT ON simulation_run TO ${appRole};

INSERT INTO permission (code, description) VALUES
    ('ANALYTICS_VIEW', 'See reports and run what-if simulations');
INSERT INTO role_permission (role_code, permission_code) VALUES
    ('HOSPITAL_ADMIN', 'ANALYTICS_VIEW'),
    ('BRANCH_MANAGER', 'ANALYTICS_VIEW');
