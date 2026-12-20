CREATE TABLE addresses (
 id varchar(24) PRIMARY KEY, user_id varchar(24) NOT NULL REFERENCES users(id),
 data jsonb NOT NULL, is_default boolean NOT NULL DEFAULT false,
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL
);
CREATE INDEX addresses_user_idx ON addresses(user_id);
CREATE UNIQUE INDEX addresses_default_idx ON addresses(user_id) WHERE is_default;
CREATE TABLE address_otp_sessions (
 user_id varchar(24) NOT NULL, phone varchar(10) NOT NULL, otp_hash varchar(64) NOT NULL,
 expires_at timestamptz NOT NULL, last_sent_at timestamptz NOT NULL, verified_at timestamptz,
 attempts integer NOT NULL DEFAULT 0, PRIMARY KEY(user_id,phone)
);
CREATE TABLE consent_records (
 id varchar(24) PRIMARY KEY, user_id varchar(24), client_id text NOT NULL, policy_version text NOT NULL,
 accepted boolean NOT NULL, accepted_at timestamptz NOT NULL, platform text, ip_address text, user_agent text
);
CREATE INDEX consent_user_idx ON consent_records(user_id,policy_version,accepted_at DESC);
CREATE INDEX consent_client_idx ON consent_records(client_id,policy_version,accepted_at DESC);
