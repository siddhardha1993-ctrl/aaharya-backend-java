CREATE TABLE product_reviews (
 id varchar(24) PRIMARY KEY,
 product_id varchar(24) NOT NULL,
 user_id varchar(24) NOT NULL,
 order_id varchar(24) NOT NULL,
 rating integer NOT NULL CHECK (rating BETWEEN 1 AND 5),
 title varchar(100),
 comment varchar(1000),
 images jsonb NOT NULL DEFAULT '[]',
 created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(product_id,user_id,order_id)
);
CREATE INDEX reviews_product_date ON product_reviews(product_id,created_at DESC);
CREATE INDEX reviews_order_user ON product_reviews(order_id,user_id);
