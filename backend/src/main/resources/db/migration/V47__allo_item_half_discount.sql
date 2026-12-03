-- Preserve original item prices and quantities across financial adjustments.
ALTER TABLE order_items ADD COLUMN half_discount_quantity integer NOT NULL DEFAULT 0;
ALTER TABLE order_items ADD CONSTRAINT order_items_half_discount_quantity_check
    CHECK (half_discount_quantity >= 0 AND half_discount_quantity <= quantity);
