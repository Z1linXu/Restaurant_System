#!/usr/bin/env python3
"""Exercise item discounts and the $10 preset against the owned localhost MOCK store."""
from decimal import Decimal, ROUND_HALF_UP
import json
import secrets

import five_orders
import runtime


def cents(value):
    return value.quantize(Decimal('.01'), ROUND_HALF_UP)


def check_amounts(detail, gross, discount):
    amounts = detail['amounts']
    net = gross - discount
    tax = cents(net * Decimal('.14975'))
    assert [amounts[key] for key in ('gross', 'discount', 'net', 'tax', 'total')] == [
        gross, discount, net, tax, net + tax,
    ]
    return amounts


def main():
    config = runtime.config()
    assert runtime.sql(config, """
        select count(*) from stores where id=1 and name='SYNTHETIC Allo QA' and printing_mode='MOCK'
        """) == '1'
    assert runtime.sql(config, "select count(*) from printer_configs where printer_type<>'MOCK' or ip_address is not null") == '0'
    assert int(runtime.sql(config, "select max(version::int) from flyway_schema_history where success")) >= 47
    owner = five_orders.Api()
    owner.token = owner.call('/auth/login', 'POST', {
        'login_identifier': 'allo_owner', 'password': config['owner_password'],
    })['access_token']
    frontdesk = five_orders.Api()
    frontdesk.token = frontdesk.call('/auth/login', 'POST', {
        'login_identifier': config['frontdesk_username'], 'password': config['frontdesk_password'],
    })['access_token']

    catalog = owner.call('/menu/catalog?store_id=1')
    chicken = next(item for group in catalog['categories'] for item in group['items'] if item['sku'] == 'AN_C1')
    shrimp = five_orders.option(chicken, 'r_extra_grilled_shrimp')
    gross_one = Decimal(str(chicken['base_price'])) + Decimal(str(shrimp['price_delta']))
    gross = gross_one * 2
    reduction = cents(gross_one / 2)
    draft = owner.call('/orders', 'POST', {
        'store_id': 1,
        'order_type': 'pickup',
        'pickup_no': 'SYN-HALF-' + secrets.token_hex(5),
        'items': [{
            'menu_item_id': chicken['id'], 'quantity': 2,
            'options': [{'option_id': shrimp['id'], 'quantity': 1, 'option_price_snapshot': str(shrimp['price_delta'])}],
        }],
    })
    order_id = draft['id']
    order = owner.call(f'/orders/{order_id}/submit', 'POST')
    assert order['status'] == 'completed'
    initial_jobs = five_orders.wait_jobs(owner, order_id)
    initial_renderings = {job['id']: job['rendered_text_snapshot'] for job in initial_jobs}
    endpoint = f'/allo/stores/1/sales/orders/{order_id}'
    initial = frontdesk.call(endpoint)
    line = initial['items'][0]
    assert line['quantity'] == 2 and line['line_amount'] == gross

    def change(action, **attributes):
        before = frontdesk.call(endpoint)
        request = {
            'request_key': secrets.token_hex(16), 'expected_revision': before['order']['current_revision'],
            'action': action, **attributes,
        }
        preview = frontdesk.call(endpoint + '/preview', 'POST', request)
        assert frontdesk.call(endpoint) == before
        result = frontdesk.call(endpoint + '/adjustments', 'POST', request)
        assert result['amounts'] == preview['after']
        assert result['order']['current_revision'] == before['order']['current_revision'] + 1
        assert frontdesk.call(endpoint + '/adjustments', 'POST', request) == result
        return result, request

    selected = [{'item_id': line['id'], 'quantity': 1}]
    half, request = change('ITEM_HALF_OFF', items=selected)
    assert half['item_discount_amount'] == reduction and half['order_discount_amount'] == 0
    check_amounts(half, gross, reduction)
    half_line = half['items'][0]
    assert half_line['quantity'] == 2 and half_line['line_amount'] == gross
    assert half_line['half_discount_quantity'] == 1 and half_line['half_discount_amount'] == reduction
    assert half_line['net_line_amount'] == gross - reduction
    frontdesk.call(endpoint + '/adjustments', 'POST', {**request, 'items': [{**selected[0], 'quantity': 2}]}, expected=(409,))
    frontdesk.call(endpoint + '/adjustments', 'POST', {**request, 'request_key': secrets.token_hex(16)}, expected=(409,))

    stacked, _ = change('DISCOUNT', discount_type='AMOUNT', discount_value=10, discount_name='$10 OFF')
    assert stacked['item_discount_amount'] == reduction and stacked['order_discount_amount'] == 10
    assert stacked['order']['discount_name'] == '$10 OFF'
    amounts = check_amounts(stacked, gross, reduction + 10)
    modern = owner.call(f'/orders/{order_id}?financial_view=2')
    legacy = owner.call(f'/orders/{order_id}')
    assert modern['total_amount'] == legacy['total_amount'] == amounts['total']
    assert modern['net_amount'] == legacy['subtotal_amount'] == amounts['net']
    report = owner.call('/allo/stores/1/sales/reports', 'POST', {})
    assert report['discount'] >= amounts['discount'] and report['total'] >= amounts['total']

    latest = owner.call(f'/orders/{order_id}/reprint', 'POST', {
        'receipt_type': 'FRONTDESK_RECEIPT', 'idempotency_key': secrets.token_hex(16),
    })
    text = latest['rendered_text_snapshot']
    assert latest['status'] == 'PRINTED'
    assert '50% OFF' in text and '$' + five_orders.money(amounts['total']) in text
    check_amounts(change('REMOVE_ITEM_HALF_OFF', items=selected)[0], gross, Decimal(10))
    restored = change('REMOVE_DISCOUNT')[0]
    check_amounts(restored, gross, Decimal(0))
    assert restored['items'][0]['half_discount_quantity'] == 0
    assert restored['items'][0]['quantity'] == 2 and restored['items'][0]['line_amount'] == gross
    latest_jobs = owner.call(f'/orders/{order_id}/print-jobs')
    assert len(latest_jobs) == len(initial_jobs) + 1
    assert {job['id']: job['rendered_text_snapshot'] for job in latest_jobs if job['id'] in initial_renderings} == initial_renderings
    assert any(job['module_code'] == 'GRAB' and 'x2' in job['rendered_text_snapshot'] for job in initial_jobs)

    print(json.dumps(five_orders.json_safe({
        'result': 'PASS', 'order_id': order_id, 'item_discount': reduction, 'order_discount': 10,
        'stacked_amounts': amounts, 'item_original': gross, 'item_after_half': gross - reduction,
        'frozen_print_artifacts_unchanged': True, 'receipt': text,
    }), ensure_ascii=False))


if __name__ == '__main__':
    main()
