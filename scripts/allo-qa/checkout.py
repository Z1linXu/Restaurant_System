#!/usr/bin/env python3
"""Exercise Allô checkout using only the existing isolated, endpoint-free localhost MOCK fixture."""
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
import json
import secrets
import sys
from pathlib import Path
import runtime
from five_orders import Api, json_safe
from promotions import login

SALES = '/allo/stores/1/sales'
def main():
    cfg = runtime.config()
    assert runtime.sql(cfg,"select count(*) from stores where id=1 and name='SYNTHETIC Allo QA' and printing_mode='MOCK'")=='1'
    assert runtime.sql(cfg,"select count(*) from printer_configs where printer_type<>'MOCK' or ip_address is not null")=='0'
    assert runtime.sql(cfg,"select max(version::int) from flyway_schema_history where success")=='49'
    front = login(cfg,cfg['frontdesk_username'],'frontdesk_password')
    owner = login(cfg,'allo_owner','owner_password')
    sku = next(i for c in owner.call('/menu/catalog?store_id=1')['categories'] for i in c['items'] if i['sku']=='AN_C1')
    tag=secrets.token_hex(4)
    def make(pickup):
        request={'store_id':1,'order_type':'pickup' if pickup else 'dine_in','items':[{'menu_item_id':sku['id'],'quantity':1,'options':[]}]}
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
    assert quote['total']==Decimal('14.94') and detail(dine)['order']['discount_coupon_id'] is None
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
    assert after['cash_amount']-initial['cash_amount']==quote['total']
    assert after['card_amount']-initial['card_amount']==quote['total']
    assert after['zero_count']-initial['zero_count']==1 and after['coupon_count']-initial['coupon_count']==3
    frozen=front.call(SALES+'/reports','POST',{})
    assert frozen['payments']==after and frozen['collected']==after['cash_amount']+after['card_amount']
    assert 'Card / 刷卡' in frozen['rendered_text'] and 'Pending / 待登记' in frozen['rendered_text']
    Api().call(SALES+'/pending-takeouts',expected=(401,403))
    front.call('/allo/stores/99999/sales/pending-takeouts',expected=(403,404))
    return {'result':'PASS','orders':[dine,zero,pickup,carry,unpaid],'report_id':frozen['report_id'],'checks':[
        'partial and full coupon','stale amount rollback','duplicate and competing Pads','correct method','pickup without redispatch',
        'refund register','overnight pickup','daily and frozen receipt','historical isolation','unauthenticated/foreign store denied']}
if __name__=='__main__':
    print(json.dumps(json_safe(main()),ensure_ascii=False))
