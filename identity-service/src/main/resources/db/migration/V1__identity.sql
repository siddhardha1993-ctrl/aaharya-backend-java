CREATE TABLE users (
 id varchar(24) PRIMARY KEY,
 email varchar(320) UNIQUE,
 password varchar(255),
 name text NOT NULL,
 role varchar(32) NOT NULL,
 phone varchar(40) UNIQUE,
 is_phone_verified boolean NOT NULL DEFAULT false,
 is_active boolean NOT NULL DEFAULT true,
 must_change_password boolean NOT NULL DEFAULT false,
 google_id text,
 picture text,
 is_google_user boolean NOT NULL DEFAULT false,
 google_emails jsonb NOT NULL DEFAULT '[]',
 permissions jsonb NOT NULL DEFAULT '[]',
 address text,
 store_name text,
 store_description text,
 store_logo text,
 gstin text,
 return_window_days integer,
 fcm_tokens jsonb NOT NULL DEFAULT '[]',
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL
);
CREATE TABLE otp_sessions (
 phone varchar(10) PRIMARY KEY,
 otp_hash varchar(64) NOT NULL,
 expires_at timestamptz NOT NULL,
 last_sent_at timestamptz NOT NULL,
 attempts integer NOT NULL DEFAULT 0,
 whatsapp_message_id text,
 whatsapp_delivery_status text,
 whatsapp_status_timestamp timestamptz,
 whatsapp_failure_code text,
 whatsapp_failure_title text,
 whatsapp_failure_details text
);
CREATE INDEX users_role_idx ON users(role);
