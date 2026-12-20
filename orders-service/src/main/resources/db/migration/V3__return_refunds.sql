CREATE TABLE return_refunds (
 id varchar(24) PRIMARY KEY,
 return_id varchar(24) NOT NULL UNIQUE REFERENCES returns(id),
 order_id varchar(24) NOT NULL REFERENCES orders(id),
 data jsonb NOT NULL,
 created_at timestamptz NOT NULL
);
CREATE UNIQUE INDEX credit_notes_return_unique_idx ON credit_notes(return_id) WHERE return_id IS NOT NULL;
