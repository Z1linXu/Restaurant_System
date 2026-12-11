-- Only tracked in-store orders have a row. Historical completed orders are never assumed paid.
CREATE TABLE allo_checkouts (
    order_id bigint PRIMARY KEY REFERENCES orders(id),
    method varchar(4) CHECK (method IN ('CARD','CASH','ZERO')),
    received numeric(12,2) NOT NULL DEFAULT 0 CHECK (received >= 0),
    payment_date date,
    paid_at timestamptz,
    actor_name varchar(200),
    coupon_amount numeric(12,2) NOT NULL DEFAULT 0 CHECK (coupon_amount >= 0),
    coupon_name varchar(120),
    version integer NOT NULL DEFAULT 0,
    CHECK ((method IS NULL AND paid_at IS NULL AND payment_date IS NULL AND received=0 AND version=0)
        OR (method IS NOT NULL AND paid_at IS NOT NULL AND payment_date IS NOT NULL AND version>0)),
    CHECK (method IS DISTINCT FROM 'ZERO' OR received=0)
);
CREATE INDEX allo_checkout_pending ON allo_checkouts(order_id) WHERE method IS NULL;
CREATE INDEX allo_checkout_day ON allo_checkouts(payment_date);
CREATE TABLE allo_checkout_events (
    id bigserial PRIMARY KEY,
    order_id bigint NOT NULL REFERENCES allo_checkouts(order_id),
    request_key varchar(100) NOT NULL,
    request_body text NOT NULL,
    action varchar(10) NOT NULL CHECK (action IN ('SETTLE','CORRECT','BALANCE')),
    method varchar(4) NOT NULL CHECK (method IN ('CARD','CASH','ZERO')),
    business_date date NOT NULL,
    recorded_at timestamptz NOT NULL,
    actor_id bigint NOT NULL REFERENCES users(id),
    actor_name varchar(200) NOT NULL,
    card_delta numeric(12,2) NOT NULL,
    cash_delta numeric(12,2) NOT NULL,
    UNIQUE(order_id, request_key)
);
CREATE INDEX allo_checkout_event_day ON allo_checkout_events(business_date, order_id);
