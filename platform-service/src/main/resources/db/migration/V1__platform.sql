CREATE TABLE media_audit(id bigserial PRIMARY KEY, actor_id varchar(24) NOT NULL, url text NOT NULL, created_at timestamptz NOT NULL DEFAULT now());
