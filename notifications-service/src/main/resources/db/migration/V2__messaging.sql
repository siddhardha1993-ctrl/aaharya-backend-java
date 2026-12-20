CREATE TABLE outbox_events (
 id varchar(36) PRIMARY KEY, routing_key text NOT NULL, body jsonb NOT NULL,
 available_at timestamptz NOT NULL, sent_at timestamptz, attempts integer NOT NULL DEFAULT 0
);
CREATE INDEX outbox_pending_idx ON outbox_events(available_at) WHERE sent_at IS NULL;
CREATE TABLE inbox_events (
 event_id varchar(36) PRIMARY KEY, received_at timestamptz NOT NULL DEFAULT now()
);
