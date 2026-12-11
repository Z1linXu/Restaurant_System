package com.restaurant.system.allo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AlloCheckoutLedger {
    private final JdbcTemplate db;

    public AlloCheckoutLedger(JdbcTemplate db) { this.db = db; }

    public void track(long orderId) {
        db.update("insert into allo_checkouts(order_id) values (?) on conflict (order_id) do nothing", orderId);
    }

    public Map<String,Object> payment(long orderId) {
        var rows = db.queryForList("""
            select method,received,payment_date,paid_at,actor_name,coupon_amount,coupon_name,version,
                (select min(e.business_date) from allo_checkout_events e where e.order_id=c.order_id
                    and e.action in ('SETTLE','BALANCE') and e.card_delta+e.cash_delta>0) as first_received_on
            from allo_checkouts c where order_id=?
            """, orderId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String,Object>> history(long orderId) {
        return db.queryForList("""
            select action,method,business_date,recorded_at,actor_name,card_delta,cash_delta
            from allo_checkout_events where order_id=? order by id
            """, orderId);
    }

    public List<Map<String,Object>> pending(long store, boolean pickupOnly, LocalDate saleDate, boolean carryOver) {
        return db.queryForList("""
            select o.id,o.order_type,o.pickup_no,o.table_no,o.total_amount,o.submitted_at
            from allo_checkouts c join orders o on o.id=c.order_id
            where o.store_id=? and c.method is null and o.status='completed'
              and (not ? or o.order_type in ('pickup','takeout'))
              and (cast(? as date) is null or o.submitted_at::date=cast(? as date)
                   or (? and o.submitted_at::date<cast(? as date)))
            order by o.submitted_at,o.id
            """,store,pickupOnly,saleDate,saleDate,carryOver,saleDate);
    }

    public Map<String,Object> summary(long store, LocalDate date, boolean carryOver) {
        var data = db.queryForMap("""
            select count(*) filter(where c.coupon_name is not null) as coupon_count,
                   coalesce(sum(c.coupon_amount),0) as coupon_amount
            from allo_checkouts c join orders o on o.id=c.order_id where o.store_id=? and c.payment_date=?
            """,store,date);
        data.putAll(db.queryForMap("""
            with order_day as (
                select e.order_id, (array_agg(e.method order by e.id desc))[1] as final_method,
                       bool_or(e.action='SETTLE' and e.method='ZERO') as zero_settled,
                       bool_or(e.action in ('SETTLE','BALANCE') and e.card_delta+e.cash_delta>0) as collected,
                       sum(e.card_delta) as card, sum(e.cash_delta) as cash,
                       count(*) filter(where e.action='BALANCE' and e.card_delta<0) as card_refunds,
                       count(*) filter(where e.action='BALANCE' and e.cash_delta<0) as cash_refunds,
                       sum(-e.card_delta) filter(where e.action='BALANCE' and e.card_delta<0) as card_refunded,
                       sum(-e.cash_delta) filter(where e.action='BALANCE' and e.cash_delta<0) as cash_refunded
                from allo_checkout_events e join orders o on o.id=e.order_id
                where o.store_id=? and e.business_date=? group by e.order_id
            )
            select count(*) filter(where collected and final_method='CARD') as card_count,
                   count(*) filter(where collected and final_method='CASH') as cash_count,
                   count(*) filter(where zero_settled) as zero_count,
                   coalesce(sum(card),0) as card_amount, coalesce(sum(cash),0) as cash_amount,
                   coalesce(sum(card_refunds),0) as card_refund_count, coalesce(sum(cash_refunds),0) as cash_refund_count,
                   coalesce(sum(card_refunded),0) as card_refunded, coalesce(sum(cash_refunded),0) as cash_refunded
            from order_day
            """,store,date));
        var outstanding = pending(store,false,date,carryOver);
        data.put("pending",outstanding);
        data.put("pending_amount",outstanding.stream().map(o -> (BigDecimal)o.get("total_amount")).reduce(BigDecimal.ZERO,BigDecimal::add));
        // Earlier completed orders had no tender capture. Their sales amounts remain in the sales columns.
        data.putAll(db.queryForMap("""
            select count(*) as legacy_count,coalesce(sum(o.total_amount),0) as legacy_amount
            from orders o where o.store_id=? and o.submitted_at::date=? and o.status='completed'
            and o.external_source is null and o.financial_mode is distinct from 'EXTERNAL_PLATFORM'
            and not exists(select 1 from allo_checkouts c where c.order_id=o.id)
            """,store,date));
        return data;
    }
}
