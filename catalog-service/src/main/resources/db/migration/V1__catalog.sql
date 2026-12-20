CREATE TABLE catalog_entries (
 id varchar(24) PRIMARY KEY,
 kind varchar(24) NOT NULL,
 slug text,
 name text NOT NULL,
 category_id varchar(24),
 subcategory_id varchar(24),
 brand_id varchar(24),
 seller_id varchar(24),
 price numeric(18,2),
 stock integer NOT NULL DEFAULT 0,
 rating numeric(5,2) NOT NULL DEFAULT 0,
 review_count integer NOT NULL DEFAULT 0,
 discount numeric(7,2) NOT NULL DEFAULT 0,
 active boolean NOT NULL DEFAULT true,
 featured boolean NOT NULL DEFAULT false,
 new_arrival boolean NOT NULL DEFAULT false,
 approval text,
 data jsonb NOT NULL,
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL,
 version bigint NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX catalog_slug_unique ON catalog_entries(kind,slug) WHERE kind IN ('category','brand','product');
CREATE INDEX catalog_category_idx ON catalog_entries(kind,category_id);
CREATE INDEX catalog_product_visibility ON catalog_entries(kind,active,approval);
CREATE INDEX catalog_seller_idx ON catalog_entries(kind,seller_id);
