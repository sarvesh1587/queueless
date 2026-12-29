-- Written with the business change, published afterwards. Outside row-level security, because the relay works
-- for all hospitals. It never holds a patient's name or contact details.
CREATE TABLE outbox_event (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid REFERENCES organization,
    type            text        NOT NULL,
    payload         jsonb       NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    published_at    timestamptz
);
CREATE INDEX outbox_event_unpublished ON outbox_event (id) WHERE published_at IS NULL;
CREATE INDEX outbox_event_published ON outbox_event (published_at) WHERE published_at IS NOT NULL;

-- Which consumer has already handled which event. Written in the same transaction as the consumer's work.
CREATE TABLE processed_message (
    consumer     text        NOT NULL,
    event_id     uuid        NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);
CREATE INDEX processed_message_age ON processed_message (processed_at);

CREATE TABLE notification (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization,
    -- The event that asked for it. A second delivery of that event finds this row and stops.
    event_id        uuid        NOT NULL,
    user_id         uuid REFERENCES app_user,
    patient_id      uuid,
    type            text        NOT NULL,
    title           text        NOT NULL,
    body            text        NOT NULL,
    read_at         timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CHECK (user_id IS NOT NULL OR patient_id IS NOT NULL),
    CONSTRAINT notification_event_once UNIQUE (event_id),
    CONSTRAINT notification_tenant_key UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, patient_id) REFERENCES patient (organization_id, id)
);
CREATE INDEX notification_inbox ON notification (organization_id, user_id, created_at DESC);

-- What really happened on each channel. CAPTURED means written to a local file and NOT sent.
CREATE TABLE notification_delivery (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    notification_id uuid        NOT NULL,
    channel         text        NOT NULL CHECK (channel IN ('IN_APP', 'EMAIL', 'SMS')),
    status          text        NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SENT', 'CAPTURED', 'FAILED')),
    attempts        integer     NOT NULL DEFAULT 0,
    last_error      text,
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT notification_delivery_once UNIQUE (notification_id, channel),
    FOREIGN KEY (organization_id, notification_id) REFERENCES notification (organization_id, id)
);

SELECT isolate_tenant(t::regclass) FROM unnest(ARRAY ['notification', 'notification_delivery']) t;

GRANT SELECT, INSERT, UPDATE, DELETE ON outbox_event TO ${appRole};
GRANT SELECT, INSERT, DELETE ON processed_message TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON notification, notification_delivery TO ${appRole};
