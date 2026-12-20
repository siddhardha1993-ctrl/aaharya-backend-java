CREATE TABLE app_configs (
 id varchar(24) PRIMARY KEY,
 key text NOT NULL UNIQUE,
 android_min_version_code integer NOT NULL,
 android_latest_version_code integer NOT NULL,
 android_latest_version_name text NOT NULL,
 force_update boolean NOT NULL,
 update_title text NOT NULL,
 update_message text NOT NULL,
 play_store_url text NOT NULL,
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL
);
