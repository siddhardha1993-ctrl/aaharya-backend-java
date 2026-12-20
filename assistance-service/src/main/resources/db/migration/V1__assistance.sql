CREATE TABLE virtual_try_on_settings (
    setting_key varchar(32) PRIMARY KEY,
    daily_limit integer NOT NULL DEFAULT 3 CHECK (daily_limit BETWEEN 1 AND 100),
    image_retention_hours integer NOT NULL DEFAULT 1 CHECK (image_retention_hours BETWEEN 1 AND 168),
    updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO virtual_try_on_settings (setting_key) VALUES ('global');

CREATE TABLE virtual_try_on_requests (
    id char(24) PRIMARY KEY,
    user_id varchar(64) NOT NULL,
    product_id char(24) NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('PROCESSING', 'COMPLETED', 'FAILED')),
    result_image_url text,
    error_message varchar(280),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX virtual_try_on_user_created_idx ON virtual_try_on_requests(user_id, created_at DESC);
CREATE INDEX virtual_try_on_processing_idx ON virtual_try_on_requests(user_id, status) WHERE status = 'PROCESSING';
CREATE INDEX virtual_try_on_retention_idx ON virtual_try_on_requests(updated_at) WHERE status = 'COMPLETED' AND result_image_url IS NOT NULL;
