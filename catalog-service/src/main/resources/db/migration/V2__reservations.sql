CREATE TABLE inventory_reservations (
 operation_id varchar(100) PRIMARY KEY,
 state varchar(20) NOT NULL,
 items jsonb NOT NULL,
 expires_at timestamptz NOT NULL,
 created_at timestamptz NOT NULL
);
CREATE INDEX inventory_expiry_idx ON inventory_reservations(state,expires_at);
