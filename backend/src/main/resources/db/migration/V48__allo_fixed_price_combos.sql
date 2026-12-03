CREATE TABLE allo_fixed_combos (
    id bigserial PRIMARY KEY,
    store_id bigint NOT NULL REFERENCES stores(id),
    name varchar(120) NOT NULL,
    name_zh varchar(120),
    name_fr varchar(120),
    price numeric(12,2) NOT NULL CHECK (price >= 0),
    enabled boolean NOT NULL,
    sort_order integer NOT NULL,
    revision bigint NOT NULL DEFAULT 1 CHECK (revision >= 1),
    selection_groups jsonb NOT NULL CHECK (jsonb_typeof(selection_groups) = 'array')
);

CREATE INDEX allo_fixed_combos_store_order ON allo_fixed_combos (store_id, sort_order, id);

-- Resolve Store-owned menu identities from the existing Allô catalog. The
-- drink category automatically includes the new independent D2 identities.
WITH allo_categories AS (
    SELECT s.id AS store_id,
           min(c.id) FILTER (WHERE c.code = 'APPETIZER') AS appetizer_id,
           min(c.id) FILTER (WHERE c.code = 'NOODLE') AS noodle_id,
           min(c.id) FILTER (WHERE c.code = 'RICE') AS rice_id,
           min(c.id) FILTER (WHERE c.code = 'DESSERT') AS dessert_id,
           min(c.id) FILTER (WHERE c.code = 'DRINK') AS drink_id
      FROM stores s
      JOIN menu_categories c ON c.store_id = s.id
     WHERE current_database() = 'restaurant_allo_nouilles_test'
       AND s.id = 1 AND s.organization_id = 1 AND s.code = 'ALLO_NOUILLES_TEST'
       AND c.is_active
     GROUP BY s.id
    HAVING count(*) FILTER (WHERE c.code = 'APPETIZER') = 1
       AND count(*) FILTER (WHERE c.code = 'NOODLE') = 1
       AND count(*) FILTER (WHERE c.code = 'RICE') = 1
       AND count(*) FILTER (WHERE c.code = 'DESSERT') = 1
       AND count(*) FILTER (WHERE c.code = 'DRINK') = 1
), presets(name, name_zh, price, sort_order, appetizers, mains, desserts, drinks) AS (
    VALUES ('04 Combo Solo', '04 单人套餐', 17.99, 4, 1, 1, 0, 1),
           ('05 Combo Duo', '05 双人套餐', 34.99, 5, 1, 2, 0, 1),
           ('06 Combo Famille', '06 家庭套餐', 69.99, 6, 2, 4, 1, 4)
)
INSERT INTO allo_fixed_combos (store_id, name, name_zh, name_fr, price, enabled, sort_order, selection_groups)
SELECT c.store_id, p.name, p.name_zh, p.name, p.price, true, p.sort_order,
       jsonb_agg(jsonb_build_object('group_code', g.code, 'quantity', g.qty,
                                   'category_ids', g.categories, 'item_ids', '[]'::jsonb)
                 ORDER BY g.position)
  FROM allo_categories c
 CROSS JOIN presets p
 CROSS JOIN LATERAL (
       VALUES (1, 'APPETIZERS', p.appetizers, jsonb_build_array(c.appetizer_id)),
              (2, 'MAIN_COURSES', p.mains, jsonb_build_array(c.noodle_id, c.rice_id)),
              (3, 'DESSERTS', p.desserts, jsonb_build_array(c.dessert_id)),
              (4, 'DRINKS', p.drinks, jsonb_build_array(c.drink_id))
 ) AS g(position, code, qty, categories)
 WHERE g.qty > 0
 GROUP BY c.store_id, p.name, p.name_zh, p.price, p.sort_order
 ORDER BY p.sort_order;
