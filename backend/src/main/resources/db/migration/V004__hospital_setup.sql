-- Hospital applications: the row waits as PENDING until a super admin activates it.
ALTER TABLE organization
    ADD COLUMN contact_name  text CHECK (length(btrim(contact_name)) BETWEEN 2 AND 120),
    ADD COLUMN contact_email text CHECK (length(contact_email) <= 254),
    ADD COLUMN contact_phone text CHECK (contact_phone ~ '^\+[1-9][0-9]{7,14}$');

-- One row for the whole platform. The check keeps it at one.
CREATE TABLE platform_settings (
    id                   integer PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    applications_open    boolean     NOT NULL DEFAULT true,
    booking_horizon_days integer     NOT NULL DEFAULT 60 CHECK (booking_horizon_days BETWEEN 1 AND 365),
    reminder_lead_hours  integer     NOT NULL DEFAULT 24 CHECK (reminder_lead_hours BETWEEN 1 AND 168),
    offer_minutes        integer     NOT NULL DEFAULT 30 CHECK (offer_minutes BETWEEN 5 AND 720),
    version              integer     NOT NULL DEFAULT 0,
    updated_at           timestamptz NOT NULL DEFAULT now()
);
INSERT INTO platform_settings DEFAULT VALUES;

-- Setting urgency is a clinical decision, so it is granted to a person and not to every receptionist.
ALTER TABLE role_assignment ADD COLUMN can_set_urgency boolean NOT NULL DEFAULT false;

-- A weekday without a row is a closed day.
CREATE TABLE branch_hours (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    branch_id       uuid        NOT NULL,
    weekday         integer     NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    opens           time        NOT NULL,
    closes          time        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CHECK (closes > opens),
    CONSTRAINT branch_hours_one_per_day UNIQUE (branch_id, weekday),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id)
);
INSERT INTO branch_hours (organization_id, branch_id, weekday, opens, closes)
SELECT organization_id, id, d, '09:00', '18:00' FROM branch, generate_series(1, 6) d;

CREATE TABLE branch_holiday (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    branch_id       uuid        NOT NULL,
    holiday_date    date        NOT NULL,
    name            text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 120),
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT branch_holiday_once UNIQUE (branch_id, holiday_date),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id)
);

CREATE TABLE department (
    id                    uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id       uuid        NOT NULL,
    branch_id             uuid        NOT NULL,
    name                  text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 120),
    code                  text        NOT NULL CHECK (code ~ '^[A-Z0-9]{1,10}$'),
    -- A booked patient who has not arrived this long after the slot is marked as a no-show.
    no_show_after_minutes integer     NOT NULL DEFAULT 30 CHECK (no_show_after_minutes BETWEEN 5 AND 240),
    active                boolean     NOT NULL DEFAULT true,
    version               integer     NOT NULL DEFAULT 0,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT department_code_unique UNIQUE (branch_id, code),
    CONSTRAINT department_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id)
);

CREATE TABLE consultation_type (
    id               uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id  uuid        NOT NULL,
    department_id    uuid        NOT NULL,
    name             text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 120),
    duration_minutes integer     NOT NULL CHECK (duration_minutes BETWEEN 5 AND 240),
    active           boolean     NOT NULL DEFAULT true,
    version          integer     NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT consultation_type_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, department_id) REFERENCES department (organization_id, id)
);
CREATE UNIQUE INDEX consultation_type_name_unique ON consultation_type (department_id, lower(name));

-- The branch follows from the department. The display name is the professional one, such as "Dr Meera Iyer".
CREATE TABLE doctor (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization,
    user_id         uuid        NOT NULL REFERENCES app_user,
    department_id   uuid        NOT NULL,
    display_name    text        NOT NULL CHECK (length(btrim(display_name)) BETWEEN 2 AND 120),
    registration_no text CHECK (length(registration_no) <= 60),
    active          boolean     NOT NULL DEFAULT true,
    version         integer     NOT NULL DEFAULT 0,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT doctor_once_per_organization UNIQUE (organization_id, user_id),
    CONSTRAINT doctor_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, department_id) REFERENCES department (organization_id, id)
);

-- Weekly working hours in the branch's own time zone. A break is the gap between two rows.
CREATE TABLE doctor_schedule (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    doctor_id       uuid        NOT NULL,
    weekday         integer     NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    starts          time        NOT NULL,
    ends            time        NOT NULL,
    -- Percentage of this period kept free of bookings, for people who walk in.
    walk_in_share   integer     NOT NULL DEFAULT 0 CHECK (walk_in_share BETWEEN 0 AND 100),
    created_at      timestamptz NOT NULL DEFAULT now(),
    CHECK (ends > starts),
    FOREIGN KEY (organization_id, doctor_id) REFERENCES doctor (organization_id, id)
);
CREATE INDEX doctor_schedule_doctor ON doctor_schedule (doctor_id, weekday);

CREATE TABLE doctor_time_off (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    doctor_id       uuid        NOT NULL,
    starts_at       timestamptz NOT NULL,
    ends_at         timestamptz NOT NULL,
    reason          text CHECK (length(reason) <= 200),
    created_at      timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at),
    FOREIGN KEY (organization_id, doctor_id) REFERENCES doctor (organization_id, id)
);
CREATE INDEX doctor_time_off_doctor ON doctor_time_off (doctor_id, ends_at);

-- Turns on tenant isolation for a table. Later migrations use it too..
CREATE FUNCTION isolate_tenant(target regclass) RETURNS void
    LANGUAGE plpgsql AS
$$
BEGIN
    EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', target);
    EXECUTE format('CREATE POLICY tenant_isolation ON %s USING (organization_id = current_org_id()) '
                       'WITH CHECK (organization_id = current_org_id())', target);
END
$$;
REVOKE ALL ON FUNCTION isolate_tenant(regclass) FROM PUBLIC;

SELECT isolate_tenant(t::regclass)
FROM unnest(ARRAY ['branch_hours', 'branch_holiday', 'department', 'consultation_type', 'doctor',
    'doctor_schedule', 'doctor_time_off']) t;

GRANT SELECT, UPDATE ON platform_settings TO ${appRole};
GRANT UPDATE ON role_assignment TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON department, consultation_type, doctor TO ${appRole};
-- Plans for the future, replaced as a whole. No history points at them.
GRANT SELECT, INSERT, UPDATE, DELETE ON branch_hours, branch_holiday, doctor_schedule, doctor_time_off TO ${appRole};

INSERT INTO permission (code, description) VALUES
    ('PLATFORM_MANAGE',   'Activate hospitals and change platform settings'),
    ('SETUP_VIEW',        'See departments, doctors and visit types'),
    ('HOSPITAL_SETUP',    'Change branches, departments, visit types and doctors'),
    ('STAFF_MANAGE',      'Add and remove staff'),
    ('SCHEDULE_OWN',      'Change one''s own time off'),
    ('AUDIT_VIEW',        'Read the audit trail');

INSERT INTO role_permission (role_code, permission_code) VALUES
    ('SUPER_ADMIN',    'PLATFORM_MANAGE'),
    ('HOSPITAL_ADMIN', 'SETUP_VIEW'),
    ('HOSPITAL_ADMIN', 'HOSPITAL_SETUP'),
    ('HOSPITAL_ADMIN', 'STAFF_MANAGE'),
    ('HOSPITAL_ADMIN', 'AUDIT_VIEW'),
    ('BRANCH_MANAGER', 'SETUP_VIEW'),
    ('BRANCH_MANAGER', 'STAFF_MANAGE'),
    ('RECEPTIONIST',   'BRANCH_VIEW'),
    ('RECEPTIONIST',   'SETUP_VIEW'),
    ('DOCTOR',         'BRANCH_VIEW'),
    ('DOCTOR',         'SETUP_VIEW'),
    ('DOCTOR',         'SCHEDULE_OWN');
