CREATE TABLE coupons (
 id varchar(24) PRIMARY KEY,
 code text NOT NULL UNIQUE,
 description text,
 discount_type text NOT NULL,
 discount_value numeric(18,2) NOT NULL,
 min_order_value numeric(18,2) NOT NULL DEFAULT 0,
 max_discount numeric(18,2),
 usage_limit integer NOT NULL DEFAULT 1,
 used_count integer NOT NULL DEFAULT 0,
 valid_from timestamptz,
 valid_until timestamptz,
 active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL,
 version bigint NOT NULL DEFAULT 0
);
CREATE TABLE wishlist_users (user_id varchar(24) PRIMARY KEY);
CREATE TABLE wishlist_items (
 user_id varchar(24) NOT NULL REFERENCES wishlist_users(user_id),
 product_id varchar(24) NOT NULL,
 added_at timestamptz NOT NULL,
 PRIMARY KEY(user_id,product_id)
);
CREATE TABLE coupon_redemptions (
 operation_id varchar(100) PRIMARY KEY,
 code text NOT NULL,
 state text NOT NULL,
 created_at timestamptz NOT NULL
);
