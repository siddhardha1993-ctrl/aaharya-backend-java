CREATE TABLE support_tickets (
 id varchar(24) PRIMARY KEY, reference text NOT NULL UNIQUE, customer_id varchar(24) NOT NULL,
 status text NOT NULL, category text NOT NULL, priority text NOT NULL, data jsonb NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX support_customer_idx ON support_tickets(customer_id,updated_at DESC);
CREATE INDEX support_status_idx ON support_tickets(status,priority);
CREATE TABLE support_attachments (
 id varchar(24) PRIMARY KEY, ticket_id varchar(24) NOT NULL REFERENCES support_tickets(id),
 filename varchar(180) NOT NULL, content_type text NOT NULL, data bytea NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now()
);
