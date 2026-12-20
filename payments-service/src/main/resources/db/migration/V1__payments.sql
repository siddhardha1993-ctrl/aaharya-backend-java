CREATE TABLE payment_settings (
 id integer PRIMARY KEY, data jsonb NOT NULL, version bigint NOT NULL DEFAULT 0
);
INSERT INTO payment_settings(id,data) VALUES (1,'{"codEnabled":true,"onlinePaymentEnabled":true,"codMinAmount":0,"codMaxAmount":0,"businessName":"","businessAddress":"","gstin":"","homeState":"Telangana","returnWindowDays":7}');
CREATE TABLE payment_transactions (
 id varchar(24) PRIMARY KEY, gateway_id text NOT NULL UNIQUE, order_id varchar(24), customer_id varchar(24),
 request_key text UNIQUE, amount numeric(18,2) NOT NULL, currency text NOT NULL, status text NOT NULL,
 payment_id text, customer_name text, customer_phone text, customer_email text, raw_response jsonb,
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL DEFAULT 0
);
CREATE INDEX payment_customer_idx ON payment_transactions(customer_id,created_at DESC);
CREATE INDEX payment_order_idx ON payment_transactions(order_id);
CREATE INDEX payment_phone_idx ON payment_transactions(customer_phone,created_at DESC);
CREATE TABLE payment_refunds (
 refund_id text PRIMARY KEY, gateway_id text NOT NULL, amount numeric(18,2) NOT NULL,
 status text NOT NULL, raw_response jsonb, updated_at timestamptz NOT NULL
);
