CREATE TABLE device_tokens (
 user_id varchar(24) NOT NULL, token text NOT NULL, PRIMARY KEY(user_id,token)
);
CREATE TABLE notifications (
 id varchar(24) PRIMARY KEY, user_id varchar(24) NOT NULL, title text NOT NULL, body text NOT NULL,
 type text NOT NULL, order_id varchar(24), product_id varchar(24), data jsonb NOT NULL DEFAULT '{}',
 read boolean NOT NULL DEFAULT false, created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now(), source_event varchar(36) UNIQUE
);
CREATE INDEX notification_user_date ON notifications(user_id,created_at DESC);
CREATE TABLE push_deliveries (
 id bigserial PRIMARY KEY, notification_id varchar(24) NOT NULL REFERENCES notifications(id),
 token text NOT NULL, attempts integer NOT NULL DEFAULT 0, available_at timestamptz NOT NULL DEFAULT now(),
 sent_at timestamptz, UNIQUE(notification_id,token)
);
