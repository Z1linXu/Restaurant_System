#!/usr/bin/env python3
"""Exercise Allô checkout using only the existing isolated, endpoint-free localhost MOCK fixture."""
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
import json
import secrets
from datetime import date, timedelta
import runtime
from five_orders import Api, json_safe
from promotions import login, selection

SALES = '/allo/stores/1/sales'
def main():
    cfg = runtime.config()
    assert runtime.sql(cfg,"select count(*) from stores where id=1 and name='SYNTHETIC Allo QA' and printing_mode='MOCK'")=='1'
    assert runtime.sql(cfg,"select count(*) from printer_configs where printer_type<>'MOCK' or ip_address is not null")=='0'
    assert runtime.sql(cfg,"select max(version::int) from flyway_schema_history where success")=='50'
    front = login(cfg,cfg['frontdesk_username'],'frontdesk_password')
    owner = login(cfg,'allo_owner','owner_password')
    sku = next(i for c in owner.call('/menu/catalog?store_id=1')['categories'] for i in c['items'] if i['sku']=='AN_C1')
    tag=secrets.token_hex(4)
    def make(pickup,items=None):
        request={'store_id':1,'order_type':'pickup' if pickup else 'dine_in','items':items or [{'menu_item_id':sku['id'],'quantity':1,'options':[]}]}
        if pickup: request['pickup_no']='QA-'+secrets.token_hex(5)
        else: request['table_no']='TEST-2'
        draft=front.call('/orders','POST',request)
        return front.call('/orders/'+str(draft['id'])+'/submit','POST')['id']
    def detail(order): return front.call(f'{SALES}/orders/{order}')
    def post(order,req,expected=(200,),suffix=''):
        return front.call(f'{SALES}/orders/{order}/checkout'+suffix,'POST',req,expected)
    def intent(order,method='CARD',action='SETTLE',**extra):
        source=detail(order)
        return {'request_key':secrets.token_hex(16),'action':action,'method':method,
                'expected_revision':source['order']['current_revision'],'payment_version':source['payment']['version'],
                'expected_total':str(source['amounts']['total']),**extra}
    def preset(name,kind,value):
        ps=owner.call(SALES+'/coupons','POST',{'name':name+' '+tag,'discount_type':kind,'value':value,'enabled':True})
        p=next(p for p in ps if p['name']==name+' '+tag)
        return {'id':p['id'],'revision':p['revision']}
    def summary(): return front.call(SALES+'/overview')['payments']
    def jobs(order):
        return runtime.sql(cfg,f"select concat((select count(*) from order_dispatch_outbox where order_id={order}),':',(select count(*) from kitchen_tasks where order_id={order}))")
    def pend():return {o['id'] for o in front.call(SALES+'/pending-takeouts')}
    five=preset('QA five','AMOUNT',5)
    free=preset('QA large','AMOUNT',1000)
    initial=summary()
    dine=make(False)
    path=f'{SALES}/orders/{dine}'
    r=intent(dine,coupon=five)
    quote=post(dine,r,suffix='/preview')
    assert quote['cash_total']==Decimal('14.95') and quote['total']==Decimal('14.94') and detail(dine)['order']['discount_coupon_id'] is None
    post(dine,r,(409,))
    assert detail(dine)['order']['discount_coupon_id'] is None and detail(dine)['payment']['method'] is None
    r['expected_total']=str(quote['total'])
    settled=post(dine,r)
    assert settled['order']['status']=='completed' and settled['payment']['method']=='CARD'
    assert settled['payment']['received']==quote['total'] and settled['payment']['coupon_amount']==5
    assert post(dine,r)['payment']==settled['payment']
    post(dine,{**r,'method':'CASH'},(409,))
    post(dine,{**r,'request_key':secrets.token_hex(16)},(409,))
    corrected=post(dine,intent(dine,'CASH','CORRECT'))
    assert corrected['payment']['received']==quote['cash_total'] and corrected['payment']['cash_rounding']==Decimal('0.01')
    assert corrected['payment']['method']=='CASH' and len(corrected['payment_history'])==2
    assert corrected['payment_history'][-1]['card_delta']==-quote['total']
    zero=make(True); assert zero in pend()
    before_jobs=jobs(zero)
    r0=intent(zero,'ZERO',coupon=free,expected_total='0.00')
    assert post(zero,r0,suffix='/preview')['total']==0
    assert post(zero,r0)['payment']['method']=='ZERO' and zero not in pend() and jobs(zero)==before_jobs
    pickup=make(True); orig=jobs(pickup); assert pickup in pend()
    assert detail(pickup)['amounts']['collected']==0
    stale=intent(pickup)
    # Same-key replay and two different payment intents both serialize on the order.
    race=[(stale,(200,409)),({**stale,'method':'CASH','request_key':secrets.token_hex(16)},(200,409))]
    with ThreadPoolExecutor(2) as pool:
        results=list(pool.map(lambda args:post(pickup,*args),race))
    assert sum('payment' in row for row in results)==1 and len(detail(pickup)['payment_history'])==1
    assert pickup not in pend() and jobs(pickup)==orig
    # Physically collected money remains until staff register an actual refund after voiding.
    paid=detail(pickup)
    front.call(f'{SALES}/orders/{pickup}/adjustments','POST',{'action':'VOID_ORDER','expected_revision':paid['order']['current_revision'],'request_key':secrets.token_hex(16)})
    voided=detail(pickup)
    assert voided['amounts']['total']==0 and voided['amounts']['collected']==paid['payment']['received']
    refunded=post(pickup,intent(pickup,paid['payment']['method'],'BALANCE'))
    assert refunded['payment']['received']==0
    # Carry a real synthetic pending pickup over midnight, keeping the clock and Store timezone untouched.
    carry=make(True)
    runtime.sql(cfg,f"update orders set submitted_at=submitted_at-interval '1 day' where id={carry} and pickup_no like 'QA-%' and store_id=1 returning id")
    assert carry in pend()
    rc=intent(carry,'CARD',coupon=five,expected_total=str(quote['total']))
    assert post(carry,rc)['payment']['payment_date']==front.call(SALES+'/overview')['business_date']
    unpaid=make(True); assert unpaid in pend()
    after=summary()
    assert after['cash_amount']-initial['cash_amount']==quote['cash_total']
    assert after['cash_rounding']-initial['cash_rounding']==Decimal('0.01')
    assert after['card_amount']-initial['card_amount']==quote['total']
    assert after['zero_count']-initial['zero_count']==1 and after['coupon_count']-initial['coupon_count']==3
    frozen=front.call(SALES+'/reports','POST',{})
    assert frozen['payments']==after and frozen['collected']==after['cash_amount']+after['card_amount']
    assert 'Card / 刷卡' in frozen['rendered_text'] and 'Pending / 待登记' in frozen['rendered_text']
    def previous_day(order):
        # Shift only the owned synthetic pickup and its original settlement, after staff adjustments.
        assert detail(order)['order']['pickup_no'].startswith('QA-')
        runtime.sql(cfg,f"""with shifted as (
            update allo_checkout_events set business_date=business_date-1,recorded_at=recorded_at-interval '1 day'
            where order_id={order} and action='SETTLE' returning order_id
        ), header as (
            update allo_checkouts set payment_date=payment_date-1,paid_at=paid_at-interval '1 day'
            where order_id in(select order_id from shifted) returning order_id
        ) update orders set submitted_at=submitted_at-interval '1 day' where id in(select order_id from header) returning id""")
    night=make(True)
    post(night,intent(night,'ZERO',coupon=free,expected_total='0.00'))
    def adjust(order,action):
        front.call(f'{SALES}/orders/{order}/adjustments','POST',{'action':action,'expected_revision':detail(order)['order']['current_revision'],'request_key':secrets.token_hex(16)})
    adjust(night,'REMOVE_COUPON')
    previous_day(night)
    refund=make(True)
    post(refund,intent(refund,'CARD'))
    adjust(refund,'VOID_ORDER')
    previous_day(refund)
    yesterday=date.fromisoformat(frozen['business_date'])-timedelta(days=1)
    def previous_summary():return front.call(f'{SALES}/overview?date={yesterday}')['payments']
    prior=previous_summary(); today_before=summary()
    collected=post(night,intent(night,'CARD','BALANCE'))
    assert collected['can_correct_payment'] and collected['payment']['received']>0
    assert previous_summary()==prior and summary()['card_count']==today_before['card_count']+1
    post(night,intent(night,'CASH','CORRECT'))
    post(refund,intent(refund,'CARD','BALANCE'))
    today_after=summary()
    assert previous_summary()==prior and today_after['cash_count']==today_before['cash_count']+1
    assert today_after['card_count']==today_before['card_count'] and today_after['card_refund_count']==today_before['card_refund_count']+1
    assert today_after['card_refunded']-today_before['card_refunded']==collected['payment']['received']
    assert today_after['card_amount']-today_before['card_amount']==-collected['payment']['received']
    assert today_after['cash_amount']-today_before['cash_amount']==collected['cash_total']
    def edit_request(i,action,**kw):
        d=detail(i)
        return {'action':action,'expected_revision':d['order']['current_revision'],
                'expected_payment_version':d['payment']['version'],'request_key':secrets.token_hex(16),**kw}
    def edit(i,r,expected=(200,),preview=False):
        return front.call(f'{SALES}/orders/{i}/'+('preview' if preview else 'adjustments'),'POST',r,expected)
    def overview(): return front.call(SALES+'/overview')
    def live():
        d=overview()
        stats=owner.call('/admin/analytics/summaries?store_id=1&range=today&anchor_date='+d['business_date'])
        daily=stats['sales_daily_summaries'][0]
        assert daily['net_sales']==d['total']==stats['channel_sales']['totals']['total']['revenue']
        assert sum(r['sales_amount'] for r in stats['sales_hourly_summaries'])==d['total']
        assert sum(r['sales_amount'] for r in stats['menu_item_sales_summaries'])==d['total']
        assert stats['store_performance_summaries'][0]['sales_amount']==d['total']
        assert daily['order_count']==d['order_count']
        assert d['coupon_discount']+d['other_discount']==d['discount']
        assert d['collected']-d['reconciliation']['expected']==d['reconciliation']['difference']
        return d
    catalog={i['sku']:i for c in owner.call('/menu/catalog?store_id=1')['categories'] for i in c['items']}
    def line(code,n=1): return {'menu_item_id':catalog['AN_'+code]['id'],'quantity':n,'options':[]}
    fifty=dict(discount_type='PERCENT',discount_value=50,discount_name='50% Off')
    ten=dict(discount_type='AMOUNT',discount_value=10,discount_name='$10 OFF')
    card=make(True,[line('C2',2)])
    paid=post(card,intent(card))
    assert paid['payment']['received']==Decimal('39.07')
    baseline=live(); count=jobs(card)
    initial_print=front.call(SALES+'/reports','POST',{})
    r=edit_request(card,'DISCOUNT',**fifty)
    preview=edit(card,r,preview=True)
    assert preview['sync_tender'] and preview['after']['collected']==Decimal('19.53')
    assert detail(card)['payment']==paid['payment']
    changed=edit(card,r)
    assert changed['payment']['method']=='CARD' and changed['payment']['received']==Decimal('19.53')
    assert changed['payment']['version']==2 and len(changed['payment_history'])==2
    event=changed['payment_history'][-1]
    assert event['card_delta']==Decimal('-19.54') and not event['cash_delta'] and event['action']=='AMEND'
    assert event['business_date']==paid['payment']['payment_date']
    assert edit(card,r)['payment_history']==changed['payment_history']
    edit(card,{**r,'discount_value':25},(409,))
    edit(card,{**r,'request_key':secrets.token_hex(16)},(409,))
    now=live()
    assert now['total']-baseline['total']==now['collected']-baseline['collected']==Decimal('-19.54')
    assert now['payments']['card_refunded']==baseline['payments']['card_refunded']
    assert now['payments']['cash_amount']==baseline['payments']['cash_amount']
    assert now['reconciliation']['difference']==baseline['reconciliation']['difference'] and jobs(card)==count
    assert card not in [o['id'] for o in now['reconciliation']['open']]
    report=front.call(SALES+'/reports','POST',{})
    assert '实收减应收' in report['rendered_text'] and '其中 Coupon' in report['rendered_text']
    assert '已收调整' not in report['rendered_text'] and '应收变化: $-19.54' in report['rendered_text']
    oldprint=front.call(SALES+'/reports/print','POST',{'report_id':initial_print['report_id'],'request_key':secrets.token_hex(16)})
    assert 'Total incl. Tax: $'+str(initial_print['total']) in oldprint['rendered_text_snapshot']
    receipt=front.call(f'/orders/{card}/reprint','POST',{'receipt_type':'FRONTDESK_RECEIPT','idempotency_key':secrets.token_hex(16)})
    assert '$19.53' in receipt['rendered_text_snapshot']
    assert edit(card,edit_request(card,'APPLY_COUPON',coupon=five))['payment']['coupon_amount']==5
    previous=summary()
    zeroed=edit(card,edit_request(card,'APPLY_COUPON',coupon=free))
    assert zeroed['payment']['received']==0 and zeroed['payment']['method']=='CARD'
    assert summary()['card_count']==previous['card_count']-1 and summary()['zero_count']==previous['zero_count']+1
    restored=edit(card,edit_request(card,'REMOVE_COUPON'))
    assert restored['payment']['received']==Decimal('39.07') and restored['payment']['coupon_name'] is None
    assert summary()['card_count']==previous['card_count']
    cash=make(False,[line('C2'),line('A4'),selection(catalog['AN_B4'],codes=('choice_thin',))])
    posted=post(cash,intent(cash,'CASH'))
    assert posted['payment']['received']==Decimal('52.85')
    snap=live()
    rc=edit_request(cash,'DISCOUNT',**ten)
    current=edit(cash,rc)
    assert current['amounts']['total']==Decimal('41.36') and current['payment']['received']==Decimal('41.35')
    assert current['payment']['cash_rounding']==current['payment_history'][-1]['rounding_delta']==Decimal('-0.01')
    assert current['payment_history'][-1]['cash_delta']==Decimal('-11.50')
    assert current['payment_due']==current['payment']['received'] and cash not in [o['id'] for o in overview()['reconciliation']['open']]
    assert edit(cash,rc)['payment']==current['payment']
    ticket=front.call(f'/orders/{cash}/reprint','POST',{'receipt_type':'FRONTDESK_RECEIPT','idempotency_key':secrets.token_hex(16)})['rendered_text_snapshot']
    assert '$41.36' in ticket and 'Cash rounding: $-0.01' in ticket and 'Cash paid: $41.35' in ticket
    daily=front.call(SALES+'/reports','POST',{})
    assert '现金取整' in daily['rendered_text']
    assert daily['payments']['cash_rounding']-snap['payments']['cash_rounding']==Decimal('-0.01')
    assert live()['payments']['cash_amount']-snap['payments']['cash_amount']==Decimal('-11.50')
    stale=edit_request(cash,'REMOVE_DISCOUNT')
    card_again=post(cash,intent(cash,'CARD','CORRECT'))
    assert card_again['payment']['received']==Decimal('41.36') and card_again['payment']['cash_rounding'] is None
    assert card_again['payment_history'][-1]['rounding_delta']==Decimal('0.01')
    edit(cash,stale,(409,))
    cleared=edit(cash,edit_request(cash,'REMOVE_DISCOUNT'))
    assert cleared['payment']['method']=='CARD' and cleared['payment']['received']==Decimal('52.85')
    single=cleared['items'][0]['id']
    half=edit(cash,edit_request(cash,'ITEM_HALF_OFF',items=[{'item_id':single,'quantity':1}]))
    assert half['payment']['received']==half['amounts']['total']<Decimal('52.85')
    void=edit(cash,edit_request(cash,'VOID_ITEMS',items=[{'item_id':single,'quantity':1}]))
    assert void['payment']==half['payment']
    assert cash in [o['id'] for o in overview()['reconciliation']['open']]
    untouched=edit(cash,edit_request(cash,'DISCOUNT',**ten))
    assert untouched['payment']==void['payment']
    actual=post(cash,intent(cash,'CARD','BALANCE'))
    post_refund=edit(cash,edit_request(cash,'REMOVE_DISCOUNT'))
    assert post_refund['payment']==actual['payment'] and post_refund['amounts']['total']>actual['payment']['received']
    assert cash in [o['id'] for o in live()['reconciliation']['open']]
    post(cash,intent(cash,'CARD','BALANCE'))
    assert cash not in [o['id'] for o in live()['reconciliation']['open']]
    uncollected=make(True)
    pending=edit(uncollected,edit_request(uncollected,'DISCOUNT',**ten))
    assert pending['payment']['method'] is None and pending['payment']['received']==0
    post(uncollected,intent(uncollected,'CASH'))
    # A v1.4 pickup preview has no payment version. Settling on a newer Pad
    # does not bump the order revision and must not let the old Pad amend that payment.
    parallel=make(True)
    modern=edit_request(parallel,'DISCOUNT',**ten)
    older={k:v for k,v in modern.items() if k!='expected_payment_version'}
    assert not edit(parallel,older,preview=True)['sync_tender']
    original=post(parallel,intent(parallel,'CARD'))
    edit(parallel,modern,(409,))
    legacy=edit(parallel,older)
    assert legacy['payment']==original['payment'] and len(legacy['payment_history'])==1
    assert edit(parallel,older)['payment_history']==legacy['payment_history']
    assert parallel in [o['id'] for o in overview()['reconciliation']['open']]
    restored=edit(parallel,edit_request(parallel,'REMOVE_DISCOUNT'))
    assert restored['payment']==original['payment']
    race=make(True)
    post(race,intent(race))
    rr=edit_request(race,'DISCOUNT',**ten)
    with ThreadPoolExecutor(2) as pool:
        concurrent=list(pool.map(lambda _:edit(race,rr),range(2)))
    assert len(detail(race)['payment_history'])==2 and concurrent[0]['payment']==concurrent[1]['payment']
    assert live()['reconciliation']['difference']==baseline['reconciliation']['difference']
    # Cash is rounded per complete bill. Switching methods and replacing a coupon
    # preserve the unrounded order and net ledger totals, including across dates.
    cash_base=live()
    coin=make(True,[line('C2',2)])
    coin_jobs=jobs(coin)
    original_cash=intent(coin,'CASH')
    wrong={**original_cash,'expected_total':'39.05'}
    post(coin,wrong,(409,))
    assert detail(coin)['payment']['method'] is None
    first=post(coin,original_cash)
    assert first['payment']['received']==Decimal('39.05') and first['payment']['cash_rounding']==Decimal('-0.02')
    assert post(coin,original_cash)['payment']==first['payment']
    assert live()['reconciliation']['difference']==cash_base['reconciliation']['difference']
    req=edit_request(coin,'DISCOUNT',**fifty)
    preview=edit(coin,req,preview=True)
    assert preview['sync_tender'] and preview['after']['total']==Decimal('19.53') and preview['after']['collected']==Decimal('19.55')
    change=edit(coin,req)
    assert change['payment']['received']==Decimal('19.55') and change['payment_history'][-1]['rounding_delta']==Decimal('0.04')
    assert change['payment']['cash_rounding']==Decimal('0.02')
    assert edit(coin,edit_request(coin,'APPLY_COUPON',coupon=free))['payment']['received']==0
    restored_cash=edit(coin,edit_request(coin,'REMOVE_COUPON'))
    assert restored_cash['payment']['received']==Decimal('39.05') and restored_cash['payment']['method']=='CASH'
    assert jobs(coin)==coin_jobs
    actual_before=summary()
    old_cash=edit(coin,edit_request(coin,'VOID_ORDER'))
    assert old_cash['payment']['received']==Decimal('39.05') and old_cash['payment_due']==0
    assert live()['reconciliation']['difference']-cash_base['reconciliation']['difference']==Decimal('39.05')
    post(coin,intent(coin,'CASH','BALANCE'))
    assert summary()['cash_refunded']-actual_before['cash_refunded']==Decimal('39.05')
    assert summary()['cash_rounding']==cash_base['payments']['cash_rounding']
    assert live()['reconciliation']['difference']==cash_base['reconciliation']['difference']
    across=make(True,[line('C2',2)])
    runtime.sql(cfg,f"update orders set submitted_at=submitted_at-interval '1 day' where id={across} and pickup_no like 'QA-%' and store_id=1 returning id")
    old_day=lambda: front.call(SALES+'/overview?date='+str(yesterday))
    prior_rec=old_day()['reconciliation']
    prior_due=prior_rec['difference']
    paid_next=post(across,intent(across,'CASH'))
    assert paid_next['payment']['received']==Decimal('39.05')
    assert live()['reconciliation']['difference']==cash_base['reconciliation']['difference']
    assert old_day()['reconciliation']['difference']-prior_due==Decimal('39.07')
    assert old_day()['reconciliation']['sale_rounding']-prior_rec['sale_rounding']==Decimal('-0.02')
    assert summary()['cash_rounding']-cash_base['payments']['cash_rounding']==Decimal('-0.02')
    def fixed(amount):
        return dict(discount_type='AMOUNT',discount_value=amount,discount_name='QA exact price')
    same=make(True,[line('C2')])
    edit(same,edit_request(same,'DISCOUNT',**fixed('8.02')))
    original=post(same,intent(same,'CASH'))
    assert original['amounts']['total']==Decimal('10.31') and original['payment']['received']==Decimal('10.30')
    change=edit_request(same,'DISCOUNT',**fixed('8.04'))
    del change['expected_payment_version']
    assert not edit(same,change,preview=True)['sync_tender']
    same_cash=edit(same,change)
    assert same_cash['amounts']['total']==Decimal('10.29') and same_cash['payment']['received']==Decimal('10.30')
    assert same_cash['payment']['cash_rounding']==Decimal('0.01')
    assert same_cash['payment_history'][-1]['cash_delta']==0 and same_cash['payment_history'][-1]['rounding_delta']==Decimal('0.02')
    assert post(same,intent(same,'CARD','CORRECT'))['payment']['received']==Decimal('10.29')
    small=make(True,[line('C2')])
    edit(small,edit_request(small,'DISCOUNT',**fixed('16.98')))
    before_small=summary()
    paid_small=post(small,intent(small,'CASH'))
    assert paid_small['amounts']['total']==Decimal('0.01') and paid_small['payment']['received']==0
    assert paid_small['can_correct_payment'] and summary()['cash_count']==before_small['cash_count']+1
    edit(small,edit_request(small,'DISCOUNT',**fixed('16.97')))
    assert summary()['zero_count']==before_small['zero_count'] and summary()['cash_count']==before_small['cash_count']+1
    assert post(small,intent(small,'CARD','CORRECT'))['payment']['received']==Decimal('0.02')
    assert live()['reconciliation']['difference']==cash_base['reconciliation']['difference']
    Api().call(SALES+'/pending-takeouts',expected=(401,403))
    front.call('/allo/stores/99999/sales/pending-takeouts',expected=(403,404))
    return {'result':'PASS','orders':[dine,zero,pickup,carry,unpaid,night,refund],'report_id':frozen['report_id'],'checks':[
        'per-order cash rounding, signed deltas, cash receipt, cash void and refund, cash next-day pickup', 'partial and full coupon','stale amount rollback','duplicate and competing Pads','correct method','pickup without redispatch',
        'refund register','overnight pickup','dated zero-to-cash balance, correction and refund','daily and frozen receipt','historical isolation','unauthenticated/foreign store denied',
        'cash & card corrections, zero and restore, coupon replacement, item discount, pending and refund exclusions',
        'legacy and new Pad pickup race, stale payment guard, concurrent retry, live analytics, final receipt, original snapshot preserved']}
if __name__=='__main__':
    print(json.dumps(json_safe(main()),ensure_ascii=False))
