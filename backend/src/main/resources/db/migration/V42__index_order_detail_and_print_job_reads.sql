-- One statement at a time, with writers remaining eligible for table locks.
SET lock_timeout = '2s';
SET statement_timeout = '2min';
SET max_parallel_maintenance_workers = 0;

-- An interrupted concurrent build can leave an invalid index. Refuse that
-- state or a conflicting definition before IF NOT EXISTS could mask it.
CREATE FUNCTION pg_temp.verify_order_read_indexes(require_all boolean)
RETURNS void
LANGUAGE plpgsql
SET search_path = pg_catalog
AS $$
DECLARE
    candidate record;
    existing oid;
BEGIN
    FOR candidate IN
        SELECT * FROM (VALUES
            ('idx_order_items_order_created', 'order_items', '(order_id, created_at, id)'),
            ('idx_order_item_options_order_item', 'order_item_options', '(order_item_id)'),
            ('idx_kitchen_tasks_order_created', 'kitchen_tasks', '(order_id, created_at, id)'),
            ('idx_frontdesk_beverage_items_order_created', 'frontdesk_beverage_items', '(order_id, created_at, id)'),
            ('idx_print_jobs_inbox_order_created', 'print_jobs', '(store_id, order_id, created_at DESC, id DESC)')
        ) AS candidates(index_name, table_name, columns)
    LOOP
        existing := to_regclass(format('public.%I', candidate.index_name));
        IF existing IS NULL AND NOT require_all THEN
            CONTINUE;
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM pg_index
            WHERE indexrelid = existing AND indisvalid AND indisready AND indislive
              AND pg_get_indexdef(existing) = format(
                  'CREATE INDEX %I ON public.%I USING btree %s',
                  candidate.index_name, candidate.table_name, candidate.columns
              )
        ) THEN
            RAISE EXCEPTION 'Index public.% has an unexpected definition or must be recovered', candidate.index_name;
        END IF;
    END LOOP;
END
$$;

SELECT pg_temp.verify_order_read_indexes(false);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_order_items_order_created
    ON public.order_items (order_id, created_at, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_order_item_options_order_item
    ON public.order_item_options (order_item_id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_kitchen_tasks_order_created
    ON public.kitchen_tasks (order_id, created_at, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_frontdesk_beverage_items_order_created
    ON public.frontdesk_beverage_items (order_id, created_at, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_print_jobs_inbox_order_created
    ON public.print_jobs (store_id, order_id, created_at DESC, id DESC);

SELECT pg_temp.verify_order_read_indexes(true);
DROP FUNCTION pg_temp.verify_order_read_indexes(boolean);

RESET max_parallel_maintenance_workers;
RESET statement_timeout;
RESET lock_timeout;
