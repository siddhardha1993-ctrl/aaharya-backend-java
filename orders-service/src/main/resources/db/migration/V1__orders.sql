CREATE TABLE orders (
 id varchar(24) PRIMARY KEY,
 customer_id varchar(24) NOT NULL,
 seller_id varchar(24),
 status text NOT NULL,
 saga_state text NOT NULL,
 request_key text,
 request_hash text,
 total_amount numeric(18,2) NOT NULL,
 data jsonb NOT NULL,
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL,
 version bigint NOT NULL DEFAULT 0,
 UNIQUE(customer_id,request_key)
);
CREATE INDEX orders_customer_idx ON orders(customer_id,created_at DESC);
CREATE INDEX orders_seller_idx ON orders(seller_id,created_at DESC);
CREATE INDEX orders_saga_idx ON orders(saga_state);
CREATE TABLE order_status_history (
 id varchar(24) PRIMARY KEY, order_id varchar(24) NOT NULL REFERENCES orders(id),
 from_status text, to_status text NOT NULL, actor_id varchar(24), created_at timestamptz NOT NULL
);
CREATE TABLE invoices (
 id varchar(24) PRIMARY KEY, order_id varchar(24) NOT NULL UNIQUE REFERENCES orders(id),
 number text NOT NULL UNIQUE, data jsonb NOT NULL, created_at timestamptz NOT NULL
);
CREATE TABLE returns (
 id varchar(24) PRIMARY KEY, order_id varchar(24) NOT NULL REFERENCES orders(id),
 status text NOT NULL, data jsonb NOT NULL, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL
);
CREATE TABLE credit_notes (
 id varchar(24) PRIMARY KEY, order_id varchar(24) NOT NULL REFERENCES orders(id),
 return_id varchar(24), number text NOT NULL UNIQUE, data jsonb NOT NULL, created_at timestamptz NOT NULL
);
CREATE TABLE sequence_counters (name text PRIMARY KEY, value bigint NOT NULL);
