-- One-time maintenance after the new application is healthy. Eligibility is
-- bounded by the reviewed stores, order ID range, and the fixed cutover time.
BEGIN;
SET LOCAL TIME ZONE 'America/Toronto';
SET LOCAL lock_timeout = '2s';
SET LOCAL statement_timeout = '20s';

CREATE TEMP TABLE takeout_close_parameters ON COMMIT DROP AS
SELECT string_to_array(:'store_ids', ',')::bigint[] AS store_ids,
       :'first_order_id'::bigint AS first_id,
       :'last_order_id'::bigint AS last_id,
       :'cutover'::timestamp AS cutover,
       localtimestamp AS executed_at;

CREATE TEMP TABLE takeout_close_orders ON COMMIT DROP AS
SELECT o.id, o.store_id, o.status AS previous_status, o.submitted_at, o.updated_at,
       o.submitted_at < date_trunc('day', p.cutover) AS prior_service_date
FROM orders o
JOIN stores s ON s.id = o.store_id
CROSS JOIN takeout_close_parameters p
WHERE o.store_id = ANY(p.store_ids)
  AND o.id BETWEEN p.first_id AND p.last_id
  AND o.order_type IN ('pickup', 'takeout')
  AND o.financial_mode = 'IN_STORE'
  AND o.external_source IS NULL AND o.external_order_id IS NULL
  AND o.status IN ('submitted', 'preparing', 'ready')
  AND o.completed_at IS NULL
  AND o.submitted_at < p.cutover
  AND s.status = 'active' AND s.lifecycle_status = 'ACTIVE'
  AND s.store_kind IN ('BUSINESS', 'VALIDATION_FIXTURE')
ORDER BY o.id FOR UPDATE OF o;

DO $$
BEGIN
    IF (SELECT count(*) FROM takeout_close_orders) > 4500 THEN
        RAISE EXCEPTION 'Historical takeout count exceeds reviewed bound';
    END IF;
END $$;

-- Previous service dates use the usual Finish handling for unfinished station
-- tasks. Keep today's kitchen and beverage work available for fulfilment.
WITH kitchen AS (
    UPDATE kitchen_tasks task
    SET status = CASE task.status WHEN 'ready_for_pickup' THEN 'served' ELSE 'cancelled' END,
        served_at = CASE WHEN task.status = 'ready_for_pickup' THEN p.executed_at ELSE task.served_at END,
        cancelled_at = CASE WHEN task.status <> 'ready_for_pickup' THEN p.executed_at ELSE task.cancelled_at END
    FROM takeout_close_orders target, takeout_close_parameters p
    WHERE task.order_id = target.id AND task.store_id = target.store_id
      AND target.prior_service_date AND task.status IN ('pending', 'in_progress', 'ready_for_pickup')
    RETURNING task.store_id
), beverages AS (
    UPDATE frontdesk_beverage_items task
    SET status = CASE task.status WHEN 'ready' THEN 'served' ELSE 'cancelled' END,
        served_at = CASE WHEN task.status = 'ready' THEN p.executed_at ELSE task.served_at END,
        cancelled_at = CASE WHEN task.status <> 'ready' THEN p.executed_at ELSE task.cancelled_at END
    FROM takeout_close_orders target, takeout_close_parameters p
    WHERE task.order_id = target.id AND task.store_id = target.store_id
      AND target.prior_service_date AND task.status IN ('pending', 'preparing', 'ready')
    RETURNING task.store_id
), finished AS (
    -- The POS rule is applied retroactively from submission so this cleanup
    -- does not report old sales as new tonight. Actual execution is audited.
    UPDATE orders o
    SET status = 'completed', completed_at = target.submitted_at
    FROM takeout_close_orders target
    WHERE o.id = target.id AND o.store_id = target.store_id
    RETURNING o.id, o.store_id, target.previous_status, target.submitted_at, target.updated_at,
              target.prior_service_date
), logged AS (
    INSERT INTO audit_logs (action, actor_name_snapshot, entity_type, entity_id,
                            store_id, summary, metadata_json, created_at)
    SELECT 'AUTO_COMPLETE_HISTORICAL_TAKEOUT', 'POS release maintenance', 'ORDER', f.id, f.store_id,
           'Applied takeout completion at submission; recorded at rollout',
           jsonb_build_object('previous_status', f.previous_status, 'effective_completed_at', f.submitted_at,
                              'previous_updated_at', f.updated_at, 'cutover', p.cutover,
                              'retired_prior_service_tasks', f.prior_service_date)::text,
           p.executed_at
    FROM finished f CROSS JOIN takeout_close_parameters p
    RETURNING store_id
)
SELECT jsonb_build_object(
    'completed', (SELECT count(*) FROM logged),
    'completed_by_store', (SELECT coalesce(jsonb_object_agg(store_id, n), '{}'::jsonb)
                           FROM (SELECT store_id, count(*) n FROM logged GROUP BY store_id) totals),
    'kitchen_tasks_closed', (SELECT count(*) FROM kitchen),
    'beverage_tasks_closed', (SELECT count(*) FROM beverages));

COMMIT;
