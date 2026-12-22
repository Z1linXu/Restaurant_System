-- Null preserves the exact-cent contract of earlier cash payments. Never infer
-- rounding from a difference that might represent a real unpaid balance.
ALTER TABLE allo_checkouts ADD COLUMN cash_rounding numeric(4,2)
    CHECK (cash_rounding BETWEEN -0.02 AND 0.02);
-- Replacing a -0.02 adjustment with +0.02 moves the daily total by +0.04.
ALTER TABLE allo_checkout_events ADD COLUMN rounding_delta numeric(4,2) NOT NULL DEFAULT 0
    CHECK (rounding_delta BETWEEN -0.04 AND 0.04);
