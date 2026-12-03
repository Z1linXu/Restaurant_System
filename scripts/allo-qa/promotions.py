#!/usr/bin/env python3
"""Verify Allô fixed-price combos, drink identities and BOGO in isolated localhost MOCK QA."""
import argparse
from collections import Counter
from decimal import Decimal
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import time

from api_safety import assignment_request
from five_orders import Api, json_safe, money, option, receipt_settings
import runtime

COMBOS = '/allo/stores/1/fixed-combos'
INITIAL = '/stores/1/orders/idempotent-submit'
MODULES = {'FRONTDESK_RECEIPT', 'GRAB', 'HOT_KITCHEN'}
C6_OPTION_PAIRS = (
    ('choice_chicken', 'choice_beef'),
    ('choice_pork', 'choice_shrimp'),
    ('choice_chicken', 'choice_pork'),
    ('choice_beef', 'choice_shrimp'),
)
DRINKS = {f'AN_D2-{index}': name for index, name in enumerate(
    ('Coke', 'Diet Coke', 'Sprite', 'Canada Dry', 'Iced Tea'), 1
)}


def login(c, username, password_key):
    api = Api()
    api.token = api.call('/auth/login', 'POST', {
        'login_identifier': username, 'password': c[password_key],
    })['access_token']
    return api


def selection(item, group=None, codes=(), bogo=False):
    result = {'menu_item_id': item['id'], 'quantity': 1, 'options': [
        {'option_id': option(item, code)['id'], 'quantity': 1,
         'option_price_snapshot': str(option(item, code)['price_delta'])}
        for code in codes
    ]}
    if group:
        result['group_code'] = group
    if bogo:
        result['bogo'] = True
    return result


def package(combo, components):
    return {'fixed_combo_id': combo['id'], 'fixed_combo_revision': combo['revision'],
            'quantity': 1, 'fixed_combo_components': components}


def request_body(revision, items, amount=None, table=None):
    key = secrets.token_hex(16)
    result = {'store_id': 1, 'organization_id': 1, 'client_order_id': key, 'idempotency_key': key,
              'order_type': 'dine_in' if table else 'pickup', 'menu_revision': revision, 'items': items}
    if table:
        result['table_no'] = table
    else:
        result['pickup_no'] = 'SYN-PROMO-' + key[:12]
    if amount is not None:
        result['expected_subtotal_amount'] = str(amount)
    return result


def jobs_for(api, order_id, batch=None):
    for _ in range(80):
        jobs = [job for job in api.call(f'/orders/{order_id}/print-jobs')
                if job.get('order_update_batch_id') == batch and job.get('reprint_source_job_id') is None]
        assert len(jobs) <= len(MODULES), 'duplicate physical dispatch intent'
        failed = [(job['module_code'], job.get('error_code')) for job in jobs if job['status'] == 'FAILED']
        assert not failed, failed
        if len(jobs) == len(MODULES) and all(job['status'] == 'PRINTED' for job in jobs):
            by_module = {job['module_code']: job for job in jobs}
            assert set(by_module) == MODULES
            assert by_module['GRAB']['rendered_text_snapshot'] == by_module['HOT_KITCHEN']['rendered_text_snapshot']
            return by_module
        time.sleep(.2)
    raise AssertionError('no complete original MOCK print job set')


def capture(jobs, evidence):
    for module, job in jobs.items():
        evidence[module] = {k: job[k] for k in ('id', 'rendered_text_snapshot')}


def submit(api, body):
    result = api.call(INITIAL, 'POST', body)
    assert result['replayed'] is False
    replay = api.call(INITIAL, 'POST', body)
    assert replay['replayed'] is True and replay['order_id'] == result['order_id']
    assert replay['payload_hash'] == result['payload_hash']
    return result['order']


def assert_combo(api, case, combo, order, components, subtotal, menu):
    assert Decimal(order['subtotal_amount']) == subtotal
    assert money(order['total_amount']) == money(subtotal + Decimal(money(subtotal * Decimal('.14975'))))
    members = order['items']
    assert Counter(row['menu_item_id'] for row in members) == Counter(x['menu_item_id'] for x in components)
    assert len({row['fixed_combo']['group_id'] for row in members}) == 1
    assert sum(Decimal(row['unit_price']) for row in members) == combo['price']
    assert sum(Decimal(row['line_amount']) for row in members) == subtotal
    assert all(row['fixed_combo']['id'] == combo['id'] and row['quantity'] == 1 for row in members)
    c6_rows = sorted((row for row in members if row['menu_item_id'] == menu['AN_C6']['id']),
                     key=lambda row: row['fixed_combo']['position'])
    for index, row in enumerate(c6_rows):
        codes = {o['option_code_snapshot'] for o in row['options']}
        assert codes.intersection({code for pair in C6_OPTION_PAIRS for code in pair}) == set(C6_OPTION_PAIRS[index])

    jobs = jobs_for(api, order['id'])
    front = jobs['FRONTDESK_RECEIPT']['rendered_text_snapshot']
    kitchen = jobs['GRAB']['rendered_text_snapshot']
    assert front.count(combo['name']) == 1 and '$' + money(combo['price']) in front
    assert 'Subtotal: $' + money(subtotal) in front
    assert combo['name'] not in kitchen
    assert len(re.findall(r'C6[^\n]*x1', kitchen)) == len(c6_rows), kitchen
    for sku, drink in DRINKS.items():
        if any(x['menu_item_id'] == menu[sku]['id'] for x in components):
            assert menu[sku]['name_en'] in front
        assert drink not in kitchen
    case['order_id'], case['subtotal'], case['total'] = order['id'], str(subtotal), money(order['total_amount'])
    capture(jobs, case.setdefault('mock_receipts', {}))


def main():
    os.umask(0o077)
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--execute', action='store_true', required=True)
    args.add_argument('--artifact-sha256', required=True)
    args.add_argument('--evidence', type=Path)
    opts = args.parse_args()

    c = runtime.config()
    artifact = json.loads((runtime.PRIVATE / 'qa-backend-process.json').read_text())
    runtime.require(__debug__, 'run without Python optimization to enable assertions')
    runtime.require(artifact['phase'] == 'runtime' and artifact['sha256'] == opts.artifact_sha256,
                    'expected owned QA artifact')
    runtime.require(hashlib.sha256(Path(artifact['jar']).read_bytes()).hexdigest() == opts.artifact_sha256,
                    'expected artifact content digest')
    runtime.require(runtime.sql(c, '''
        select count(*) from stores where id=1 and organization_id=1
          and name='SYNTHETIC Allo QA' and printing_mode='MOCK'
    ''') == '1', 'synthetic MOCK store required')
    runtime.require(runtime.sql(c, "select max(version::int) from flyway_schema_history where success") == '48',
                    'candidate migration V48 required')
    runtime.require(runtime.sql(c, '''
        select count(*) from printer_configs where printer_type<>'MOCK' or ip_address is not null
    ''') == '0', 'physical endpoints forbidden')

    owner = login(c, 'allo_owner', 'owner_password')
    staff = login(c, c['frontdesk_username'], 'frontdesk_password')
    catalog = owner.call('/menu/catalog?store_id=1')
    menu = {item['sku']: item for category in catalog['categories'] for item in category['items']}
    revision = catalog['menu_revision']
    combos = staff.call(COMBOS)
    report = {'artifact': {key: artifact[key] for key in ('sha256', 'build_sha', 'phase')},
              'checks': [], 'cases': [], 'result': 'FAIL', 'synthetic_mock_only': True}
    hot_before = None
    presentation_before = None
    dine_order = None
    try:
        assert [combo['price'] for combo in combos] == list(map(Decimal, ('17.99', '34.99', '69.99')))
        assert [[group['quantity'] for group in combo['groups']] for combo in combos] == [[1, 1, 1], [1, 2, 1], [2, 4, 1, 4]]
        staff.call(COMBOS+'?manage=true', expected=(403,))
        staff.call(COMBOS, 'POST', json_safe(combos[0]), expected=(403,))
        staff.call('/allo/stores/2/fixed-combos', expected=(403,))
        assert owner.call(COMBOS+'?manage=true')[:3] == combos
        control = owner.call(COMBOS, 'POST', json_safe({
            **combos[0], 'name': 'SYNTHETIC Combo management ' + secrets.token_hex(4), 'sort_order': 999,
        }))
        assert control['enabled'] and control['revision'] == 1
        retired = owner.call(f'{COMBOS}/{control["id"]}', 'PUT', json_safe({
            **control, 'price': '12.34', 'enabled': False,
        }))
        assert retired['price'] == Decimal('12.34') and retired['revision'] == 2 and not retired['enabled']
        owner.call(f'{COMBOS}/{control["id"]}', 'PUT', json_safe(control), expected=(409,))
        assert control['id'] not in {row['id'] for row in staff.call(COMBOS)}
        assert owner.call('/menu/catalog?store_id=1')['content_hash'] == catalog['content_hash']
        report['checks'].append('THREE_CONFIGS_SCOPED_MANAGEMENT_CATALOG_HASH_UNCHANGED')

        assert 'AN_D2' not in menu and DRINKS.keys() <= menu.keys()
        drink_ids = {menu[sku]['id'] for sku in DRINKS}
        assert len(drink_ids) == 5
        lineage = runtime.sql(c, """
            select count(*) from menu_items original join menu_items flavor
              on flavor.store_id=original.store_id and flavor.sku like 'AN_D2-%'
             and flavor.base_price=original.base_price and flavor.category_id=original.category_id
             and flavor.station_id is not distinct from original.station_id and flavor.item_type=original.item_type
            where original.store_id=1 and original.sku='AN_D2' and not original.is_active and flavor.is_active
        """)
        assert lineage == '5'
        for sku, name in DRINKS.items():
            assert name in menu[sku]['name_en'] and menu[sku]['name_zh'] and menu[sku]['name_fr']
        for combo in combos:
            group = next(group for group in combo['groups'] if group['group_code'] == 'DRINKS')
            assert all(menu[sku]['category_id'] in group['category_ids'] for sku in DRINKS)
        report['checks'].append('D2_SPLIT_INHERITS_PRICE_CATEGORY_STATION_AND_TRANSLATIONS')

        assignments = owner.call('/admin/printing/assignments?store_id=1')
        hot_before = next(row for row in assignments if row['module_code'] == 'HOT_KITCHEN')
        presentation_before = owner.call('/stores/1/receipt-presentation')
        owner.call('/admin/printing/assignments/HOT_KITCHEN', 'PUT', {**assignment_request(hot_before), 'enabled': True})
        receipt_settings(owner, 1, True)

        def app(amount=1):
            return [selection(menu['AN_A2'], 'APPETIZERS') for _ in range(amount)]

        def mains(amount=1, addon_index=None):
            return [selection(menu['AN_C6'], 'MAIN_COURSES', pair + (
                ('r_extra_grilled_shrimp',) if index == addon_index else ()
            )) for index, pair in enumerate(C6_OPTION_PAIRS[:amount])]

        def drink(*positions):
            return [selection(menu[f'AN_D2-{index}'], 'DRINKS') for index in positions]

        specs = (
            app() + mains() + drink(5),
            app() + mains(2, addon_index=0) + drink(4),
            app(2) + mains(4, addon_index=2) + [selection(menu['AN_E1'], 'DESSERTS')] + drink(1, 2, 3, 4),
        )
        paid_addon = Decimal(option(menu['AN_C6'], 'r_extra_grilled_shrimp')['price_delta'])
        for index, (config, components) in enumerate(zip(combos, specs)):
            subtotal = config['price'] + (paid_addon if index else 0)
            body = request_body(revision, [package(config, components)], subtotal)
            order = submit(owner, body)
            case = {'name': config['name']}
            report['cases'].append(case)
            assert_combo(owner, case, config, order, components, subtotal, menu)
        report['checks'].append('FIXED_PRICES_WITH_ADDONS_AND_C6_INDEPENDENT_OPTIONS_MOCK_RECEIPTS_AND_REPLAY')

        invalid = app() + [selection(menu['AN_C6'], 'MAIN_COURSES', ('choice_pork',))] + drink(5)
        rejection = owner.call(INITIAL, 'POST', request_body(revision, [package(combos[0], invalid)]), expected=(400, 409))
        assert 'TEMPLATE_GROUP' in rejection.get('message', ''), rejection
        stale = {**package(combos[0], specs[0]), 'fixed_combo_revision': 0}
        rejected = owner.call(INITIAL, 'POST', request_body(revision, [stale]), expected=(409,))
        assert rejected['error_code'] == 'FIXED_COMBO_CHANGED'
        report['checks'].append('C6_REQUIRED_CHOICES_AND_STALE_COMBO_PRICE_VALIDATED')

        b1 = menu['AN_B1']
        extra = Decimal(option(b1, 'n_extra_beef')['price_delta'])
        gross = Decimal(b1['base_price']) + extra * 2
        bogo = selection(b1, codes=('choice_thin', 'n_extra_beef'), bogo=True)
        dine = submit(owner, request_body(revision, [bogo], gross, table='TEST-1'))
        dine_order = dine['id']
        assert Decimal(dine['subtotal_amount']) == gross and len(dine['items']) == 1
        assert runtime.sql(c, f"select sum(quantity) from kitchen_tasks where order_id={int(dine_order)}") == '2'
        first = jobs_for(owner, dine_order)
        kitchen = first['GRAB']['rendered_text_snapshot']
        front = first['FRONTDESK_RECEIPT']['rendered_text_snapshot']
        assert 'BOGO' in kitchen and re.search(r'B1[^\n]*x2', kitchen), kitchen
        assert 'BOGO' in front and '$' + money(extra * 2) in front and 'Subtotal: $' + money(gross) in front, front
        bogo_case = {'name': 'BOGO', 'order_id': dine_order, 'subtotal': str(gross), 'total': money(dine['total_amount'])}
        report['cases'].append(bogo_case)
        capture(first, bogo_case.setdefault('mock_receipts', {}))

        update_body = {'idempotency_key': secrets.token_hex(16), 'expected_revision': dine['current_revision'],
                       'financial_version': 2, 'items': [package(combos[0], specs[0])]}
        added = owner.call(f'/orders/{dine_order}/updates', 'POST', update_body)
        replay = owner.call(f'/orders/{dine_order}/updates', 'POST', update_body)
        assert replay['already_processed'] is True and replay['update_batch_id'] == added['update_batch_id']
        assert Decimal(added['order']['subtotal_amount']) == gross + combos[0]['price']
        updated = jobs_for(owner, dine_order, added['update_batch_id'])
        assert ' B1 ' not in updated['GRAB']['rendered_text_snapshot']
        assert 'C6' in updated['GRAB']['rendered_text_snapshot']
        assert 'Subtotal: $' + money(combos[0]['price']) in updated['FRONTDESK_RECEIPT']['rendered_text_snapshot']
        assert jobs_for(owner, dine_order)['GRAB']['rendered_text_snapshot'] == kitchen
        source = first['GRAB']['id']
        path = f'/admin/printing/jobs/{source}/reprint'
        reprint_request = {'idempotency_key': secrets.token_hex(16)}
        original_copy = owner.call(path, 'POST', reprint_request)
        assert original_copy['id'] != source and original_copy['reprint_source_job_id'] == source
        assert original_copy['rendered_text_snapshot'] == kitchen
        assert owner.call(path, 'POST', reprint_request)['id'] == original_copy['id']
        capture(updated, bogo_case.setdefault('update_mock_receipts', {}))
        owner.call(f'/orders/{dine_order}/complete', 'POST')
        dine_order = None
        report['checks'].append('BOGO_DOUBLE_PREPARATION_AND_ADDON_BILLING_WITH_ADD_ONLY_COMBO_UPDATE_AND_REPLAY')

        business_date = owner.call('/allo/stores/1/sales/overview')['business_date']
        assert re.fullmatch(r'[0-9]{4}-[0-9]{2}-[0-9]{2}', business_date)
        owner.call(f'/admin/analytics/rebuild?store_id=1&date={business_date}', 'POST')
        analytics = owner.call(f'/admin/analytics/summaries?store_id=1&range=today&anchor_date={business_date}')
        sales_rows = analytics['menu_item_sales_summaries']
        summary = analytics['sales_daily_summaries'][0]
        assert summary['net_sales'] == sum(row['sales_amount'] for row in sales_rows)
        assert summary['net_sales'] == owner.call('/allo/stores/1/sales/overview')['collected']
        for sku in DRINKS:
            item = menu[sku]
            sales = next(row for row in sales_rows if row['menu_item_id'] == item['id'])
            recorded = runtime.sql(c, f'''
                select sum(i.quantity-i.voided_quantity)
                  from order_items i join orders o on o.id=i.order_id
                 where o.store_id=1 and o.status='completed' and o.submitted_at::date='{business_date}'
                   and i.menu_item_id={int(item["id"])} and i.status is distinct from 'cancelled'
            ''')
            assert sales['item_name_snapshot_en'] == item['name_en'] and sales['quantity_sold'] == int(recorded)
        report['checks'].append('ANALYTICS_ITEM_IDENTITIES_AND_EXACT_COLLECTED_SUM')
        report['result'] = 'PASS'
    finally:
        if dine_order is not None:
            owner.call(f'/orders/{dine_order}/complete', 'POST')
        if hot_before is not None:
            owner.call('/admin/printing/assignments/HOT_KITCHEN', 'PUT', assignment_request(hot_before))
        if presentation_before is not None:
            current = owner.call('/stores/1/receipt-presentation')
            owner.call('/stores/1/receipt-presentation', 'PUT', {
                **{k: v for k, v in presentation_before.items() if k != 'revision'}, 'expected_revision': current['revision'],
            })
        if opts.evidence:
            runtime.write_private(opts.evidence, json_safe(report))
    print(json.dumps({'result': report['result'], 'checks': report['checks'],
                      'orders': [case['order_id'] for case in report['cases']]}, ensure_ascii=False))


if __name__ == '__main__':
    main()
