ALTER TABLE order_items ADD COLUMN allo_bogo boolean;
ALTER TABLE order_items ADD COLUMN allo_fixed_combo_snapshot text;

-- Branch only deployed to the independent Allô runtime. The historic D2 keeps its ID.
WITH d2 AS (
    SELECT i.* FROM menu_items i
    JOIN stores s ON s.id = i.store_id
    JOIN menu_categories c ON c.id = i.category_id AND c.store_id = i.store_id
    WHERE s.code = 'ALLO_NOUILLES_TEST' AND i.sku = 'AN_D2' AND c.code = 'DRINK'
), flavors(code, en, zh, fr, position) AS (
    VALUES ('D2-1', 'Coke', '可口可乐', 'Coca-Cola', 1),
           ('D2-2', 'Diet Coke', '健怡可乐', 'Coke Diète', 2),
           ('D2-3', 'Sprite', '雪碧', 'Sprite', 3),
           ('D2-4', 'Canada Dry', '加拿大干姜汽水', 'Canada Dry', 4),
           ('D2-5', 'Iced Tea', '冰茶', 'Thé glacé', 5)
)
INSERT INTO menu_items (
    store_id, sku, name_en, name_zh, name_fr, base_price, cost_per_item, category_id,
    station_id, item_type, is_active, is_sold_out, sort_order, template_option_groups_enabled, created_at, updated_at
)
SELECT d.store_id, 'AN_' || f.code, f.code || ' ' || f.en, f.code || ' ' || f.zh, f.code || ' ' || f.fr,
       d.base_price, d.cost_per_item, d.category_id, d.station_id, d.item_type, true, false,
       d.sort_order, d.template_option_groups_enabled, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM d2 d CROSS JOIN flavors f;

WITH retired AS (
    UPDATE menu_items i SET is_active = false, updated_at = CURRENT_TIMESTAMP
    FROM stores s, menu_categories c
    WHERE i.store_id = s.id AND s.code = 'ALLO_NOUILLES_TEST'
      AND c.id = i.category_id AND c.store_id = i.store_id AND c.code = 'DRINK' AND i.sku = 'AN_D2'
    RETURNING i.store_id
)
UPDATE stores SET menu_revision = coalesce(menu_revision, 0) + 1, menu_updated_at = CURRENT_TIMESTAMP
WHERE id IN (SELECT store_id FROM retired);
