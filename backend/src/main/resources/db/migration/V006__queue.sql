-- One line of people. With a doctor it is that doctor's own; without, any doctor of the department serves it.
CREATE TABLE queue (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id    uuid        NOT NULL,
    branch_id          uuid        NOT NULL,
    department_id      uuid        NOT NULL,
    doctor_id          uuid,
    name               text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 120),
    -- The letters on the printed token, such as A in A-17.
    code               text        NOT NULL CHECK (code ~ '^[A-Z0-9]{1,4}$'),
    allows_remote_join boolean     NOT NULL DEFAULT false,
    active             boolean     NOT NULL DEFAULT true,
    version            integer     NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT queue_code_unique UNIQUE (branch_id, code),
    CONSTRAINT queue_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id),
    FOREIGN KEY (organization_id, department_id) REFERENCES department (organization_id, id),
    FOREIGN KEY (organization_id, doctor_id) REFERENCES doctor (organization_id, id)
);
-- A checked-in appointment must lead to exactly one queue.
CREATE UNIQUE INDEX queue_one_per_doctor ON queue (doctor_id) WHERE active AND doctor_id IS NOT NULL;
CREATE UNIQUE INDEX queue_one_pool_per_department ON queue (department_id) WHERE active AND doctor_id IS NULL;

-- The meaning of each number is explained in QueueRanker.
CREATE TABLE queue_policy (
    queue_id                  uuid PRIMARY KEY,
    organization_id           uuid        NOT NULL,
    appointment_bonus         integer     NOT NULL DEFAULT 30 CHECK (appointment_bonus BETWEEN 0 AND 240),
    priority_bonus            integer     NOT NULL DEFAULT 45 CHECK (priority_bonus BETWEEN 0 AND 240),
    urgent_bonus              integer     NOT NULL DEFAULT 120 CHECK (urgent_bonus BETWEEN 0 AND 240),
    returning_bonus           integer     NOT NULL DEFAULT 20 CHECK (returning_bonus BETWEEN 0 AND 240),
    max_bonus                 integer     NOT NULL DEFAULT 150 CHECK (max_bonus BETWEEN 0 AND 480),
    aging_after_minutes       integer     NOT NULL DEFAULT 60 CHECK (aging_after_minutes BETWEEN 0 AND 480),
    -- Above zero, or a steady stream of priority patients could hold back everyone else for ever.
    aging_factor              numeric(4, 2) NOT NULL DEFAULT 1.00 CHECK (aging_factor BETWEEN 0.10 AND 10),
    streak_limit              integer     NOT NULL DEFAULT 3 CHECK (streak_limit BETWEEN 1 AND 20),
    streak_wait_minutes       integer     NOT NULL DEFAULT 30 CHECK (streak_wait_minutes BETWEEN 0 AND 240),
    grace_minutes             integer     NOT NULL DEFAULT 15 CHECK (grace_minutes BETWEEN 0 AND 120),
    urgent_alert_minutes      integer     NOT NULL DEFAULT 20 CHECK (urgent_alert_minutes BETWEEN 1 AND 240),
    version                   integer     NOT NULL DEFAULT 0,
    updated_at                timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, queue_id) REFERENCES queue (organization_id, id)
);

-- One queue on one date. Its row is the lock for everything that happens in that queue on that day.
CREATE TABLE queue_day (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    queue_id        uuid        NOT NULL,
    service_date    date        NOT NULL,
    status          text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'PAUSED', 'CLOSED')),
    last_number     integer     NOT NULL DEFAULT 0,
    -- Goes up with every change, so a screen can tell that it missed one.
    revision        bigint      NOT NULL DEFAULT 0,
    -- Priority or booked tokens called in a row since the last walk-in.
    streak          integer     NOT NULL DEFAULT 0,
    paused_reason   text CHECK (length(paused_reason) <= 200),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT queue_day_once UNIQUE (queue_id, service_date),
    CONSTRAINT queue_day_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, queue_id) REFERENCES queue (organization_id, id)
);

CREATE TABLE service_counter (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id   uuid        NOT NULL,
    branch_id         uuid        NOT NULL,
    name              text        NOT NULL CHECK (length(btrim(name)) BETWEEN 1 AND 60),
    current_doctor_id uuid,
    active            boolean     NOT NULL DEFAULT true,
    version           integer     NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT service_counter_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id),
    FOREIGN KEY (organization_id, current_doctor_id) REFERENCES doctor (organization_id, id)
);
CREATE UNIQUE INDEX service_counter_name_unique ON service_counter (branch_id, lower(name));
CREATE UNIQUE INDEX service_counter_one_per_doctor ON service_counter (current_doctor_id) WHERE active;

CREATE TABLE queue_token (
    id                   uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id      uuid        NOT NULL,
    -- Where the number was issued. It stays when the token moves to another queue, and so does the printed code.
    issued_queue_day_id  uuid        NOT NULL,
    queue_day_id         uuid        NOT NULL,
    service_date         date        NOT NULL,
    number               integer     NOT NULL CHECK (number > 0),
    code                 text        NOT NULL,
    lane                 text        NOT NULL CHECK (lane IN ('APPOINTMENT', 'WALK_IN', 'REMOTE')),
    status               text        NOT NULL CHECK (status IN
        ('WAITING', 'CALLED', 'IN_SERVICE', 'ON_HOLD', 'SKIPPED', 'COMPLETED', 'CANCELLED', 'NO_SHOW')),
    urgency              text        NOT NULL DEFAULT 'ROUTINE'
        CHECK (urgency IN ('ROUTINE', 'PRIORITY', 'URGENT', 'EMERGENCY')),
    patient_id           uuid        NOT NULL,
    appointment_id       uuid,
    -- Whether a booked patient arrived within the grace period.
    on_time              boolean     NOT NULL DEFAULT false,
    is_returning         boolean     NOT NULL DEFAULT false,
    consultation_type_id uuid,
    serving_doctor_id    uuid,
    counter_id           uuid,
    -- The ranking clock. It moves when a token is held or returns; queued_at never does and is used for reports.
    wait_starts_at       timestamptz NOT NULL,
    waited_seconds       integer     NOT NULL DEFAULT 0,
    queued_at            timestamptz NOT NULL,
    first_called_at      timestamptz,
    called_at            timestamptz,
    started_at           timestamptz,
    completed_at         timestamptz,
    service_seconds      integer     NOT NULL DEFAULT 0 CHECK (service_seconds >= 0),
    recall_count         integer     NOT NULL DEFAULT 0,
    auto_closed          boolean     NOT NULL DEFAULT false,
    end_reason           text CHECK (length(end_reason) <= 60),
    -- The first estimate shown, compared later with what really happened.
    first_eta_at         timestamptz,
    approaching_sent_at  timestamptz,
    urgent_alert_at      timestamptz,
    version              integer     NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT queue_token_number_unique UNIQUE (issued_queue_day_id, number),
    CONSTRAINT queue_token_tenant_key UNIQUE (organization_id, id),
    CONSTRAINT queue_token_appointment_once UNIQUE (appointment_id),
    FOREIGN KEY (organization_id, issued_queue_day_id) REFERENCES queue_day (organization_id, id),
    FOREIGN KEY (organization_id, queue_day_id) REFERENCES queue_day (organization_id, id),
    FOREIGN KEY (organization_id, patient_id) REFERENCES patient (organization_id, id),
    FOREIGN KEY (organization_id, appointment_id) REFERENCES appointment (organization_id, id),
    FOREIGN KEY (organization_id, consultation_type_id) REFERENCES consultation_type (organization_id, id),
    FOREIGN KEY (organization_id, serving_doctor_id) REFERENCES doctor (organization_id, id),
    FOREIGN KEY (organization_id, counter_id) REFERENCES service_counter (organization_id, id)
);
-- A doctor has at most one patient called and one in the room.
CREATE UNIQUE INDEX queue_token_doctor_busy ON queue_token (serving_doctor_id, service_date, status)
    WHERE status IN ('CALLED', 'IN_SERVICE');
CREATE UNIQUE INDEX queue_token_patient_once ON queue_token (queue_day_id, patient_id)
    WHERE status IN ('WAITING', 'CALLED', 'IN_SERVICE', 'ON_HOLD', 'SKIPPED');
CREATE INDEX queue_token_line ON queue_token (queue_day_id, status);
CREATE INDEX queue_token_reports ON queue_token (organization_id, service_date);
CREATE INDEX queue_token_patient ON queue_token (organization_id, patient_id, service_date);

CREATE TABLE queue_event (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    token_id        uuid        NOT NULL,
    type            text        NOT NULL,
    from_status     text,
    to_status       text        NOT NULL,
    actor_id        uuid REFERENCES app_user,
    reason          text CHECK (length(reason) <= 200),
    occurred_at     timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, token_id) REFERENCES queue_token (organization_id, id)
);
CREATE INDEX queue_event_token ON queue_event (token_id, occurred_at);

-- Rolling consultation time per doctor and visit type. The zero type means "no type given".
CREATE TABLE service_time_stat (
    organization_id      uuid             NOT NULL,
    doctor_id            uuid             NOT NULL,
    consultation_type_id uuid             NOT NULL,
    average_seconds      double precision NOT NULL CHECK (average_seconds > 0),
    samples              integer          NOT NULL CHECK (samples > 0),
    updated_at           timestamptz      NOT NULL DEFAULT now(),
    PRIMARY KEY (doctor_id, consultation_type_id),
    FOREIGN KEY (organization_id, doctor_id) REFERENCES doctor (organization_id, id)
);

CREATE TABLE feedback (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    token_id        uuid        NOT NULL,
    patient_id      uuid        NOT NULL,
    rating          integer     NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment         text CHECK (length(comment) <= 1000),
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT feedback_once UNIQUE (token_id),
    FOREIGN KEY (organization_id, token_id) REFERENCES queue_token (organization_id, id),
    FOREIGN KEY (organization_id, patient_id) REFERENCES patient (organization_id, id)
);

-- Screens in waiting rooms. Only the hash of a screen's key is stored.
CREATE TABLE display_screen (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    branch_id       uuid        NOT NULL,
    name            text        NOT NULL CHECK (length(btrim(name)) BETWEEN 2 AND 60),
    key_hash        text        NOT NULL UNIQUE,
    -- Empty means every queue of the branch.
    queue_ids       uuid[]      NOT NULL DEFAULT '{}',
    active          boolean     NOT NULL DEFAULT true,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT display_screen_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id)
);

CREATE TABLE announcement (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    branch_id       uuid        NOT NULL,
    message         text        NOT NULL CHECK (length(btrim(message)) BETWEEN 2 AND 280),
    ends_at         timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, branch_id) REFERENCES branch (organization_id, id)
);
CREATE INDEX announcement_current ON announcement (branch_id, ends_at);

SELECT isolate_tenant(t::regclass)
FROM unnest(ARRAY ['queue', 'queue_policy', 'queue_day', 'service_counter', 'queue_token', 'queue_event',
    'service_time_stat', 'feedback', 'display_screen', 'announcement']) t;

GRANT SELECT, INSERT, UPDATE ON queue, queue_policy, queue_day, service_counter, queue_token, service_time_stat,
    display_screen TO ${appRole};
-- History is append-only.
GRANT SELECT, INSERT ON queue_event, feedback TO ${appRole};
GRANT SELECT, INSERT, DELETE ON announcement TO ${appRole};

INSERT INTO permission (code, description) VALUES
    ('QUEUE_VIEW',      'See a queue and its history'),
    ('QUEUE_CONFIGURE', 'Create queues and change their rules'),
    ('QUEUE_CONTROL',   'Pause, resume and close a queue for the day'),
    ('TOKEN_ISSUE',     'Give out walk-in tokens'),
    ('TOKEN_CALL',      'Call, recall, skip, hold and cancel tokens'),
    ('TOKEN_REASSIGN',  'Move a token to another queue'),
    ('URGENCY_SET',     'Record how urgent a patient is'),
    ('CONSULT',         'Start and complete a consultation'),
    ('BRANCH_OPERATE',  'Manage rooms, screens and announcements');

INSERT INTO role_permission (role_code, permission_code) VALUES
    ('HOSPITAL_ADMIN', 'QUEUE_VIEW'),
    ('HOSPITAL_ADMIN', 'QUEUE_CONFIGURE'),
    ('HOSPITAL_ADMIN', 'QUEUE_CONTROL'),
    ('HOSPITAL_ADMIN', 'BRANCH_OPERATE'),
    ('BRANCH_MANAGER', 'QUEUE_VIEW'),
    ('BRANCH_MANAGER', 'QUEUE_CONTROL'),
    ('BRANCH_MANAGER', 'TOKEN_ISSUE'),
    ('BRANCH_MANAGER', 'TOKEN_CALL'),
    ('BRANCH_MANAGER', 'TOKEN_REASSIGN'),
    ('BRANCH_MANAGER', 'BRANCH_OPERATE'),
    ('RECEPTIONIST',   'QUEUE_VIEW'),
    ('RECEPTIONIST',   'TOKEN_ISSUE'),
    ('RECEPTIONIST',   'TOKEN_CALL'),
    ('RECEPTIONIST',   'TOKEN_REASSIGN'),
    ('DOCTOR',         'QUEUE_VIEW'),
    ('DOCTOR',         'TOKEN_CALL'),
    ('DOCTOR',         'URGENCY_SET'),
    ('DOCTOR',         'CONSULT');
