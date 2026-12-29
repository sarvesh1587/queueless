CREATE EXTENSION IF NOT EXISTS btree_gist;

-- One record per person and hospital. Only what is needed to run a queue: no diagnosis, no address.
CREATE TABLE patient (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization,
    patient_number  text        NOT NULL,
    user_id         uuid REFERENCES app_user,
    full_name       text        NOT NULL CHECK (length(btrim(full_name)) BETWEEN 2 AND 120),
    phone           text CHECK (phone ~ '^\+[1-9][0-9]{7,14}$'),
    birth_year      integer CHECK (birth_year BETWEEN 1900 AND 2100),
    sex             text CHECK (sex IN ('FEMALE', 'MALE', 'OTHER')),
    version         integer     NOT NULL DEFAULT 0,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT patient_number_unique UNIQUE (organization_id, patient_number),
    CONSTRAINT patient_login_once UNIQUE (organization_id, user_id),
    CONSTRAINT patient_tenant_key UNIQUE (organization_id, id)
);
CREATE INDEX patient_phone ON patient (organization_id, phone);
CREATE INDEX patient_name ON patient (organization_id, lower(full_name) text_pattern_ops);

-- The counter behind patient numbers. Its row lock hands them out one by one.
CREATE TABLE patient_counter (
    organization_id uuid PRIMARY KEY REFERENCES organization,
    last_number     integer NOT NULL
);

-- Reception reads the code out; the patient types it in to connect the record to their login.
CREATE TABLE patient_link_code (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    patient_id      uuid        NOT NULL,
    code_hash       text        NOT NULL,
    expires_at      timestamptz NOT NULL,
    used_at         timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, patient_id) REFERENCES patient (organization_id, id)
);
CREATE INDEX patient_link_code_hash ON patient_link_code (organization_id, code_hash);

CREATE TABLE appointment (
    id                   uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id      uuid        NOT NULL,
    -- Kept with the appointment, because a doctor can move to another department later.
    branch_id            uuid        NOT NULL,
    department_id        uuid        NOT NULL,
    doctor_id            uuid        NOT NULL,
    patient_id           uuid        NOT NULL,
    consultation_type_id uuid        NOT NULL,
    starts_at            timestamptz NOT NULL,
    ends_at              timestamptz NOT NULL,
    status               text        NOT NULL CHECK (status IN
        ('OFFERED', 'BOOKED', 'CONFIRMED', 'CHECKED_IN', 'COMPLETED', 'CANCELLED', 'RESCHEDULED', 'NO_SHOW')),
    offer_expires_at     timestamptz,
    rescheduled_from_id  uuid,
    cancel_reason        text CHECK (length(cancel_reason) <= 200),
    checked_in_at        timestamptz,
    reminder_sent_at     timestamptz,
    booked_by            uuid REFERENCES app_user,
    version              integer     NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at),
    CHECK (status <> 'OFFERED' OR offer_expires_at IS NOT NULL),
    CONSTRAINT appointment_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id),
    FOREIGN KEY (organization_id, department_id) REFERENCES department (organization_id, id),
    FOREIGN KEY (organization_id, doctor_id) REFERENCES doctor (organization_id, id),
    FOREIGN KEY (organization_id, patient_id) REFERENCES patient (organization_id, id),
    FOREIGN KEY (organization_id, consultation_type_id) REFERENCES consultation_type (organization_id, id),
    FOREIGN KEY (organization_id, rescheduled_from_id) REFERENCES appointment (organization_id, id),
    -- These two decide every booking race. An offered slot is held for one patient until the offer runs out.
    CONSTRAINT appointment_doctor_free EXCLUDE USING gist
        (doctor_id WITH =, tstzrange(starts_at, ends_at) WITH &&)
        WHERE (status IN ('OFFERED', 'BOOKED', 'CONFIRMED', 'CHECKED_IN')),
    CONSTRAINT appointment_patient_free EXCLUDE USING gist
        (patient_id WITH =, tstzrange(starts_at, ends_at) WITH &&)
        WHERE (status IN ('BOOKED', 'CONFIRMED', 'CHECKED_IN'))
);
CREATE INDEX appointment_doctor_time ON appointment (organization_id, doctor_id, starts_at);
CREATE INDEX appointment_branch_time ON appointment (organization_id, branch_id, starts_at);
CREATE INDEX appointment_patient ON appointment (organization_id, patient_id, starts_at);
CREATE INDEX appointment_upcoming ON appointment (starts_at) WHERE status IN ('BOOKED', 'CONFIRMED');
CREATE INDEX appointment_offers ON appointment (offer_expires_at) WHERE status = 'OFFERED';

-- The first answer to a retried request, returned again instead of repeating the work.
CREATE TABLE idempotency_key (
    organization_id uuid        NOT NULL REFERENCES organization,
    user_id         uuid        NOT NULL REFERENCES app_user,
    key             text        NOT NULL CHECK (length(key) BETWEEN 8 AND 100),
    request_hash    text        NOT NULL,
    response        text,
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (organization_id, user_id, key)
);
CREATE INDEX idempotency_key_age ON idempotency_key (created_at);

SELECT isolate_tenant(t::regclass)
FROM unnest(ARRAY ['patient', 'patient_counter', 'patient_link_code', 'appointment', 'idempotency_key']) t;

GRANT SELECT, INSERT, UPDATE ON patient, patient_counter, patient_link_code, appointment TO ${appRole};
GRANT SELECT, INSERT, UPDATE, DELETE ON idempotency_key TO ${appRole};

INSERT INTO permission (code, description) VALUES
    ('PATIENT_VIEW',       'Search and open patient records'),
    ('PATIENT_EDIT',       'Register patients and change their details'),
    ('APPOINTMENT_VIEW',   'See a branch''s or one''s own patients'' appointments'),
    ('APPOINTMENT_MANAGE', 'Book, move, cancel and check in for patients'),
    ('PATIENT_SELF',       'Book for oneself and follow one''s own token');

INSERT INTO role_permission (role_code, permission_code) VALUES
    ('BRANCH_MANAGER', 'PATIENT_VIEW'),
    ('BRANCH_MANAGER', 'APPOINTMENT_VIEW'),
    ('BRANCH_MANAGER', 'APPOINTMENT_MANAGE'),
    ('RECEPTIONIST',   'PATIENT_VIEW'),
    ('RECEPTIONIST',   'PATIENT_EDIT'),
    ('RECEPTIONIST',   'APPOINTMENT_VIEW'),
    ('RECEPTIONIST',   'APPOINTMENT_MANAGE'),
    ('DOCTOR',         'APPOINTMENT_VIEW'),
    ('PATIENT',        'PATIENT_SELF');
