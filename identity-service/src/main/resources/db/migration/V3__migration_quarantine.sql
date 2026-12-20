CREATE TABLE migration_quarantine (
 source_collection text NOT NULL,
 source_id varchar(24) NOT NULL,
 reason text NOT NULL,
 document jsonb NOT NULL,
 captured_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(source_collection, source_id)
);
