package com.restaurant.system.allo;

import com.restaurant.system.common.auth.AuthenticatedUser;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.repository.OrderRepository;
import com.restaurant.system.order.service.OrderService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AlloCheckoutService {
    public record Request(String request_key, Integer expected_revision, Integer payment_version, String action,
                          String method, BigDecimal expected_total, AlloSalesService.CouponChoice coupon, boolean remove_coupon) {}
    public record Quote(BigDecimal total, BigDecimal tax, BigDecimal order_discount, String discount_name,
                        BigDecimal cash_total) {
        Quote(BigDecimal total, BigDecimal tax, BigDecimal orderDiscount, String name) {
            this(total,tax,orderDiscount,name,AlloMoney.cashTotal(total));
        }
    }
    private static final Set<String> ACTIVE = Set.of("submitted","preparing","ready");
    private final OrderRepository orders;
    private final OrderService lifecycle;
    private final AlloSalesService sales;
    private final AlloCheckoutLedger ledger;
    private final JdbcTemplate db;
    private final EntityManager em;

    public AlloCheckoutService(OrderRepository orders, OrderService lifecycle, AlloSalesService sales,
                               AlloCheckoutLedger ledger, JdbcTemplate db, EntityManager em) {
        this.orders=orders; this.lifecycle=lifecycle; this.sales=sales; this.ledger=ledger; this.db=db; this.em=em;
    }

    private static ResponseStatusException conflict(String reason) { return new ResponseStatusException(HttpStatus.CONFLICT,reason); }
    private static boolean cashOrCard(String method) { return "CASH".equals(method) || "CARD".equals(method); }
    private static int revision(Order order) { return order.current_revision == null ? 0 : order.current_revision; }
    private static BigDecimal due(Order order) { return "cancelled".equals(order.status) ? AlloMoney.cents(null) : AlloMoney.cents(order.total_amount); }
    private static BigDecimal share(String target, String method, BigDecimal amount) {
        return target.equals(method) ? amount : BigDecimal.ZERO;
    }
    private Order order(long store,long id,boolean lock) {
        sales.requireEnabled(store);
        Order o=lock ? orders.findByIdForUpdate(id) : orders.findById(id).orElse(null);
        if(o==null || !Objects.equals(o.store_id,store)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"ORDER_NOT_FOUND");
        if(lock) em.refresh(o,LockModeType.PESSIMISTIC_WRITE);
        if(o.kitchenMirror() || o.external_source!=null || !Set.of("dine_in","pickup","takeout").contains(o.order_type))
            throw conflict("CHECKOUT_STORE_ORDER_REQUIRED");
        return o;
    }
    private static boolean trackedOrOpenDineIn(Order o,Map<String,Object> p) {
        return (p!=null && p.get("method")==null && ("completed".equals(o.status) || ACTIVE.contains(o.status)))
            || (p==null && "dine_in".equals(o.order_type) && ACTIVE.contains(o.status));
    }
    private AlloSalesService.Adjustment adjustment(Request req) {
        if(req.coupon()!=null && req.remove_coupon()) throw conflict("CHECKOUT_COUPON_INVALID");
        if(req.coupon()==null && !req.remove_coupon()) return null;
        return new AlloSalesService.Adjustment(UUID.randomUUID().toString(),req.expected_revision(),
            req.remove_coupon()?"REMOVE_COUPON":"APPLY_COUPON",null,null,null,null,"Checkout",null,req.coupon(),null);
    }

    @Transactional(readOnly=true)
    public Quote preview(long store,long id,Request req) {
        Order o=order(store,id,false);
        if(req==null || !Objects.equals(req.expected_revision(),revision(o))) throw conflict("ORDER_REVISION_STALE");
        if(!trackedOrOpenDineIn(o,ledger.payment(id))) throw conflict("CHECKOUT_NOT_PENDING");
        var change=adjustment(req);
        if(change==null) {
            var detail=sales.detail(id);
            return new Quote(due(o),AlloMoney.determined(o).tax(),(BigDecimal)detail.get("order_discount_amount"),o.discount_name);
        }
        var preview=sales.checkoutCoupon(id,change,0L,"preview",true);
        var amounts=(AlloMoney.Amounts)preview.get("after");
        return new Quote(amounts.total(),amounts.tax(),amounts.discount().subtract((BigDecimal)preview.get("item_discount_after")),
                Objects.toString(preview.get("discount_name"),""));
    }

    @Transactional
    public Map<String,Object> apply(long store,long id,Request req,AuthenticatedUser actor) {
        if(req==null || req.request_key()==null || !req.request_key().matches("[A-Za-z0-9_-]{16,100}")
            || req.expected_revision()==null || req.payment_version()==null || req.expected_total()==null
            || req.action()==null || req.method()==null) throw conflict("CHECKOUT_REQUEST_INVALID");
        Order o=order(store,id,true);
        String body=sales.write(req);
        var replay=db.queryForList("select request_body from allo_checkout_events where order_id=? and request_key=?",String.class,id,req.request_key());
        if(!replay.isEmpty()) {
            if(!body.equals(replay.get(0))) throw conflict("IDEMPOTENCY_CONFLICT");
            return sales.detail(id);
        }
        var p=ledger.payment(id);
        int version=p==null ? 0 : ((Number)p.get("version")).intValue();
        if(req.expected_revision()!=revision(o) || req.payment_version()!=version) throw conflict("CHECKOUT_CHANGED");
        String name=actor.fullName()==null ? actor.username() : actor.fullName();
        var now=Instant.now();
        var date=sales.businessDayAt(store,now);
        var when=Timestamp.from(now);
        BigDecimal before=p==null ? BigDecimal.ZERO : (BigDecimal)p.get("received");
        String old=p==null ? null : (String)p.get("method");
        BigDecimal priorRounding = p == null ? BigDecimal.ZERO : AlloMoney.cents((BigDecimal)p.get("cash_rounding"));
        BigDecimal base;
        BigDecimal after;
        if("SETTLE".equals(req.action())) {
            if(!trackedOrOpenDineIn(o,p)) throw conflict("CHECKOUT_NOT_PENDING");
            ledger.track(id);
            var change=adjustment(req);
            if(change!=null) sales.checkoutCoupon(id,change,actor.userId(),name,false);
            base=due(o);
            if(base.compareTo(req.expected_total())!=0) throw conflict("CHECKOUT_AMOUNT_CHANGED");
            if(base.signum()==0 ? !"ZERO".equals(req.method()) : !cashOrCard(req.method())) throw conflict("CHECKOUT_METHOD_INVALID");
            after=AlloMoney.tenderTotal(base,req.method());
            if(!"completed".equals(o.status)) lifecycle.completeOrder(id);
            var couponAmount=o.discount_coupon_id==null ? BigDecimal.ZERO : (BigDecimal)sales.detail(id).get("order_discount_amount");
            db.update("""
                update allo_checkouts set method=?,received=?,cash_rounding=?,payment_date=?,paid_at=?,actor_name=?,coupon_amount=?,coupon_name=?,version=1
                where order_id=?
                """,req.method(),after,"CASH".equals(req.method()) ? after.subtract(base) : null,date,when,name,couponAmount,o.discount_coupon_id==null?null:o.discount_name,id);
        } else {
            if(old==null || req.coupon()!=null || req.remove_coupon() || !cashOrCard(req.method())) throw conflict("CHECKOUT_METHOD_INVALID");
            if(req.expected_total().compareTo(due(o))!=0) throw conflict("CHECKOUT_AMOUNT_CHANGED");
            if("CORRECT".equals(req.action())) {
                if(AlloMoney.originalAmount(p).signum()<=0 || !date.toString().equals(Objects.toString(p.get("first_received_on"),""))
                    || !cashOrCard(old) || old.equals(req.method()))
                    throw conflict("CHECKOUT_CORRECTION_INVALID");
                // Switch the registered tender, preserving any outstanding real refund.
                base=AlloMoney.originalAmount(p);
                after=AlloMoney.tenderTotal(base,req.method());
            } else if("BALANCE".equals(req.action())) {
                base=due(o);
                if(!"ZERO".equals(old) && !old.equals(req.method())) throw conflict("CHECKOUT_BALANCE_INVALID");
                // Existing exact-cent receipts retain their original contract when a
                // refund is recorded. New cash payments always use nickel totals.
                after="ZERO".equals(old) ? AlloMoney.tenderTotal(base,req.method()) : AlloMoney.registeredDue(base,p);
                if(after.compareTo(before)==0 && !("ZERO".equals(old) && base.signum()>0)) throw conflict("CHECKOUT_BALANCE_INVALID");
            } else throw conflict("CHECKOUT_REQUEST_INVALID");
            boolean rounded="CASH".equals(req.method()) && (!"CASH".equals(old) || p.get("cash_rounding")!=null);
            db.update("update allo_checkouts set method=?,received=?,cash_rounding=?,version=version+1 where order_id=?",
                req.method(),after,rounded ? after.subtract(base) : null,id);
        }
        BigDecimal card=share("CARD",req.method(),after).subtract(share("CARD",old,before));
        BigDecimal cash=share("CASH",req.method(),after).subtract(share("CASH",old,before));
        db.update("""
            insert into allo_checkout_events(order_id,request_key,request_body,action,method,business_date,recorded_at,actor_id,actor_name,card_delta,cash_delta,rounding_delta)
            values(?,?,?,?,?,?,?,?,?,?,?,?)
            """,id,req.request_key(),body,req.action(),req.method(),date,when,actor.userId(),name,card,cash,after.subtract(base).subtract(priorRounding));
        return sales.detail(id);
    }
}
