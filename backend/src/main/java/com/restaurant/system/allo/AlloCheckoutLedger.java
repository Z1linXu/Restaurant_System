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
            select method,received,cash_rounding,payment_date,paid_at,actor_name,coupon_amount,coupon_name,version,
                (select min(e.business_date) from allo_checkout_events e where e.order_id=c.order_id
                    and e.action in ('SETTLE','BALANCE') and e.card_delta+e.cash_delta-e.rounding_delta>0) as first_received_on
            from allo_checkouts c where order_id=?
            """, orderId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public boolean hasBalanceEvent(long orderId) {
        return Boolean.TRUE.equals(db.queryForObject("""
            select exists (select 1 from allo_checkout_events where order_id=? and action='BALANCE')
            """, Boolean.class, orderId));
    }

    /** Caller holds the order lock and persists both snapshots in the same transaction.
     * Use V49 CORRECT, with a server-only key namespace (client keys cannot contain ':').
     * Retain the original payment date and method, even for a temporary full discount. */
    public void correctDiscount(long id, Map<String,Object> payment, BigDecimal total, BigDecimal due, BigDecimal couponAmount,
                                String couponName, String adjustmentHash, Long actorId, String actorName) {
        var method = (String)payment.get("method");
        var delta = due.subtract((BigDecimal)payment.get("received"));
        BigDecimal rounding = "CASH".equals(method) ? due.subtract(total) : null;
        BigDecimal roundingDelta = AlloMoney.cents(rounding).subtract(AlloMoney.cents((BigDecimal)payment.get("cash_rounding")));
        int updated = db.update("""
            update allo_checkouts set received=?,cash_rounding=?,coupon_amount=?,coupon_name=?,version=version+1
            where order_id=? and version=? and method=? and received=?
            """,due,rounding,couponAmount,couponName,id,payment.get("version"),method,payment.get("received"));
        if (updated!=1) throw new IllegalStateException("CHECKOUT_CHANGED");
        db.update("""
            insert into allo_checkout_events(order_id,request_key,request_body,action,method,business_date,
                recorded_at,actor_id,actor_name,card_delta,cash_delta,rounding_delta)
            values (?,?,?,'CORRECT',?,?,clock_timestamp(),?,?,?,?,?)
            """, id,"discount:"+adjustmentHash,adjustmentHash,method,payment.get("payment_date"),actorId,actorName,
            "CARD".equals(method) ? delta : BigDecimal.ZERO,"CASH".equals(method) ? delta : BigDecimal.ZERO,roundingDelta);
    }

    public List<Map<String,Object>> history(long orderId) {
        return db.queryForList("""
            select case when action='CORRECT' and request_key like 'discount:%' then 'AMEND' else action end as action,
                   method,business_date,recorded_at,actor_name,card_delta,cash_delta,rounding_delta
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

    /** Sales belong to the order day. Cash flow belongs to the event day.
     * Show both sides of a transfer, including negative refund events, without counting it twice. */
    public Map<String,Object> reconcile(long store, LocalDate date, boolean carryOver, BigDecimal total,
                                        Map<String,Object> payments) {
        // The sale day owns the rounded amount due, the event day owns the actual
        // rounding delta. Cross-date transfers already include their cash adjustment.
        var candidates = db.queryForList("""
            select o.id,o.order_type,o.pickup_no,o.table_no,o.status,
                   to_char(o.submitted_at,'YYYY-MM-DD HH24:MI:SS') as submitted_at,
                   o.submitted_at::date as sale_date,c.method,c.received,c.cash_rounding,
                   case when o.status='cancelled' then 0 else o.total_amount end as due
            from allo_checkouts c join orders o on o.id=c.order_id
            where o.store_id=? and o.status in ('completed','cancelled')
              and (o.submitted_at::date=? or (? and o.submitted_at::date<?))
              and ((c.method is null and o.status='completed') or
                   (c.method is not null and c.received<>case when o.status='cancelled' then 0 else o.total_amount end) or
                   (o.submitted_at::date=? and c.cash_rounding is not null))
            order by o.submitted_at,o.id
            """,store,date,carryOver,date,date);
        BigDecimal saleRounding = BigDecimal.ZERO;
        var open = new java.util.ArrayList<Map<String,Object>>();
        for (var row : candidates) {
            BigDecimal orderTotal = (BigDecimal)row.get("due");
            BigDecimal due = AlloMoney.registeredDue(orderTotal,row);
            if (date.toString().equals(row.get("sale_date").toString()))
                saleRounding = saleRounding.add(due.subtract(orderTotal));
            if (row.get("method")==null || due.compareTo((BigDecimal)row.get("received"))!=0) {
                row.put("due",due);
                open.add(row);
            }
        }
        var transfers = db.queryForList("""
            select o.id,o.order_type,o.pickup_no,o.table_no,o.submitted_at::date as sale_date,
                   e.business_date as event_date, sum(e.card_delta+e.cash_delta) as amount
            from allo_checkout_events e join orders o on o.id=e.order_id
            where o.store_id=? and o.submitted_at::date<>e.business_date
              and (e.business_date=? or o.submitted_at::date=?)
            group by o.id,e.business_date having sum(e.card_delta+e.cash_delta)<>0
            order by e.business_date,o.id
            """,store,date,date);
        BigDecimal incoming = BigDecimal.ZERO, outgoing = BigDecimal.ZERO;
        for (var transfer : transfers) {
            BigDecimal amount = (BigDecimal)transfer.get("amount");
            if (date.toString().equals(transfer.get("event_date").toString())) incoming = incoming.add(amount);
            else outgoing = outgoing.add(amount);
        }
        BigDecimal expected = total.subtract((BigDecimal)payments.get("legacy_amount")).add(saleRounding).add(incoming).subtract(outgoing);
        BigDecimal received = ((BigDecimal)payments.get("card_amount")).add((BigDecimal)payments.get("cash_amount"));
        return Map.of("open",open,"sale_rounding",AlloMoney.cents(saleRounding),"transfers",transfers,"incoming",AlloMoney.cents(incoming),
            "outgoing",AlloMoney.cents(outgoing),"expected",AlloMoney.cents(expected),
            "difference",AlloMoney.cents(received.subtract(expected)));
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
                       ((array_agg(e.request_key order by e.id desc))[1] like 'discount:%'
                           and sum(e.card_delta+e.cash_delta-e.rounding_delta)=0) as corrected_zero,
                       bool_or(e.action in ('SETTLE','BALANCE') and e.card_delta+e.cash_delta-e.rounding_delta>0) as collected,
                       sum(e.rounding_delta) as rounding,
                       sum(e.card_delta) as card, sum(e.cash_delta) as cash,
                       count(*) filter(where e.action='BALANCE' and e.card_delta<0) as card_refunds,
                       count(*) filter(where e.action='BALANCE' and e.cash_delta<0) as cash_refunds,
                       sum(-e.card_delta) filter(where e.action='BALANCE' and e.card_delta<0) as card_refunded,
                       sum(-e.cash_delta) filter(where e.action='BALANCE' and e.cash_delta<0) as cash_refunded
                from allo_checkout_events e join orders o on o.id=e.order_id
                where o.store_id=? and e.business_date=? group by e.order_id
            )
            select count(*) filter(where collected and not corrected_zero and final_method='CARD') as card_count,
                   count(*) filter(where collected and not corrected_zero and final_method='CASH') as cash_count,
                   count(*) filter(where zero_settled or corrected_zero) as zero_count,
                   coalesce(sum(rounding),0) as cash_rounding,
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
