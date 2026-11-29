#!/usr/bin/env python3
"""Promote the reviewed POS read, takeout, and Chinatown display batch."""
import copy
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import urllib.request

sys.dont_write_bytecode = True
os.umask(0o077)
HERE = Path(__file__).resolve().parent
BASE = Path('/srv/restaurant-pos')
STAGING = BASE / 'staging'
PRODUCTION = BASE / 'production'
SOURCE_RELEASE = '5e1837594520ef264150cdd21e8cdfaf83fbc8cf'
MAIN_BASE = 'd89419a14e66126ed914f007506f367f920c198f'
PR = 318
GO_LIVE = datetime(2026, 11, 29, 3, 30, tzinfo=timezone.utc)
WINDOW_END = datetime(2026, 11, 29, 4, 15, tzinfo=timezone.utc)
ACTIVE_STAGE_DB = 'restaurant_pos_staging_chinatown_v41'
LEDGER_SQL = 'select version,script,checksum,success from flyway_schema_history order by installed_rank;'
V41 = '41|V41__menu_item_portion_price.sql|1328816755|t'
V42 = '42|V42__index_order_detail_and_print_job_reads.sql|-1530177095|t'
SERVICES = ('backend', 'nginx')
INDEXES = (
    'idx_order_items_order_created', 'idx_order_item_options_order_item',
    'idx_kitchen_tasks_order_created', 'idx_frontdesk_beverage_items_order_created',
    'idx_print_jobs_inbox_order_created',
)
RULE_PATH = '/admin/printing/display-rules'
CHINATOWN_OVERRIDE = {'condition': {'item_sku': 'zha_jiang_noodle', 'dictionary': 'SIZE',
                                   'semantic_code': 'REGULAR'}, 'omit': True}
STORE_IDENTITY = '1:4483_R_SAINT_DENIS,2:CHINATOWN,3:ST_CATHERINE'


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


accept = load('chinatown_acceptance', HERE.parent / 'chinatown-menu/accept-staging.py')
i, p, ops = accept.i, accept.p, accept.ops
prior = accept.release
smoke = load('production_read_smoke', HERE.parent / 'production-v26-smoke.py')


def digest(path):
    checksum = hashlib.sha256()
    with path.open('rb') as data:
        for chunk in iter(lambda: data.read(1024 * 1024), b''):
            checksum.update(chunk)
    return checksum.hexdigest()


def compose(project, path, *args):
    return i.run(['docker', 'compose', '-p', project, '-f', str(path), *args],
                 stderr=subprocess.STDOUT, env={**os.environ, 'COMPOSE_REMOVE_ORPHANS': 'false'})


def project(environment):
    return 'cloud' if environment == 'production' else 'restaurant-pos-staging'


def url(environment):
    return 'https://' + ('pos' if environment == 'production' else 'staging-pos') + '.lanzhounoodlesmtl.com'


def database(environment):
    if environment == 'production':
        return 'cloud-db-1', 'restaurant_pos'
    assert environment == 'staging'
    return 'restaurant-pos-staging-db-1', ACTIVE_STAGE_DB


def sql(environment, query, *, variables=None):
    container, logical_db = database(environment)
    pg_options = '-c TimeZone=America/Toronto -c lock_timeout=2000 -c statement_timeout=25000'
    if variables is None:
        pg_options += ' -c default_transaction_read_only=on'
    args = ['docker', 'exec', '-i', '-e', 'PGOPTIONS=' + pg_options, container,
            'sh', '-eu', '-c', 'db="$1"; shift; exec psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$db" "$@"',
            'sh', logical_db]
    for key, value in (variables or {}).items():
        args.extend(['-v', f'{key}={value}'])
    return i.run(args, input=query.encode(), stderr=subprocess.PIPE).decode().strip()


def ledger(environment):
    return sql(environment, LEDGER_SQL).splitlines()


def ready_indexes(environment):
    names = ','.join("'" + name + "'" for name in INDEXES)
    return sql(environment, f"""select count(*) from pg_index x join pg_class c on c.oid=x.indexrelid
        join pg_namespace n on c.relnamespace=n.oid where n.nspname='public'
        and c.relname in ({names}) and x.indisvalid and x.indisready and x.indislive""") == str(len(INDEXES))


def resources(*, gate=True):
    disk = os.statvfs('/')
    available_memory = int(Path('/proc/meminfo').read_text().split('MemAvailable:')[1].split()[0])
    load = os.getloadavg()
    if gate:
        assert disk.f_bavail * disk.f_frsize >= 5 * 1024**3 and available_memory >= 1024**2
        assert load[0] < 2.0, 'Shared host load is too high'
    return {'load': load, 'disk': i.run(['df', '-h', '/']).decode(), 'docker': i.run(['docker', 'system', 'df']).decode()}


def runtime(environment, source_sha=SOURCE_RELEASE):
    prj = project(environment)
    app = {key: i.inspect(f'{prj}-{key}-1') for key in SERVICES}
    assert all(row['State']['Running'] for row in app.values())
    assert all(row['Config']['Labels']['org.opencontainers.image.revision'] == source_sha for row in app.values())
    env = ops.env_of(app['backend'])
    db, db_name = database(environment)
    db_state = i.inspect(db)
    network = prj + '_restaurant-pos'
    assert set(app['backend']['NetworkSettings']['Networks']) == {network}
    assert network in db_state['NetworkSettings']['Networks']
    assert env['APP_ENVIRONMENT'] == environment and env['DB_NAME'] == db_name and env['DB_PORT'] == '5432'
    assert env['DB_HOST'] in ('db', db, db_state['NetworkSettings']['Networks'][network]['IPAddress'])
    assert env['UBER_EATS_WORKER_ENABLED'] == ('true' if environment == 'production' else 'false')
    assert not any(env.get(key) for key in ('SPRING_DATASOURCE_URL', 'SPRING_APPLICATION_JSON', 'SPRING_CONFIG_IMPORT'))
    mounts = [mount for mount in db_state['Mounts'] if mount['Destination'] == '/var/lib/postgresql/data']
    assert len(mounts) == 1 and mounts[0]['RW']
    if environment == 'staging':
        assert env['APP_PRINTING_ALLOWED_MODES'] == 'DISABLED,MOCK'
        assert env['APP_PRINTING_ENDPOINT_CONFIGURATION_ENABLED'] == 'false'
        assert env['UBER_EATS_ENABLED'] == 'false'
        assert (mounts[0]['Type'], mounts[0].get('Name')) == ('volume', 'restaurant-pos-staging_chinatown_postgres')
    else:
        assert env['UBER_EATS_ENABLED'] == 'true'
        assert db_state['State']['Health']['Status'] == 'healthy'
        assert (mounts[0]['Type'], mounts[0]['Source']) == (
            'bind', '/home/ubuntu/Restaurant_System/deployment/cloud/data/postgres')
    return app


def config_paths(environment, root, images, before):
    active = (PRODUCTION / 'current.compose.json' if environment == 'production'
              else STAGING / f'chinatown-parity-{SOURCE_RELEASE}' / 'target.private.json')
    current = json.loads(ops.private_file(active).read_text())
    candidate = copy.deepcopy(current)
    for key in SERVICES:
        config = current['services'][key]
        assert config['image'] == before[key]['Image']
        assert {k: v.replace('$$', '$') for k, v in config['environment'].items()} == ops.env_of(before[key])
        for compose_key, container_key in (('entrypoint', 'Entrypoint'), ('command', 'Cmd')):
            value = config.get(compose_key)
            if isinstance(value, list):
                value = [entry.replace('$$', '$') for entry in value]
            assert value == before[key]['Config'][container_key], compose_key
        assert config.get('user', '') == before[key]['Config']['User']
        assert config.get('working_dir', '') == before[key]['Config']['WorkingDir']
        host = before[key]['HostConfig']
        assert config['mem_limit'] == host['Memory'] and config['memswap_limit'] == host['MemorySwap']
        assert config['cpus'] == host['NanoCpus'] / 1e9 and config['restart'] == host['RestartPolicy']['Name']
        network = project(environment) + '_restaurant-pos'
        assert config['networks']['restaurant-pos']['ipv4_address'] == before[key]['NetworkSettings']['Networks'][network]['IPAddress']
        assert {(v['source'], v['target'], not v.get('read_only', False)) for v in config.get('volumes', [])} == {
            (v['Source'], v['Destination'], v['RW']) for v in before[key]['Mounts']}
        candidate['services'][key]['image'] = images[key]
        candidate['services'][key]['labels']['org.opencontainers.image.revision'] = SHA
    rollback = root / 'rollback.private.json'
    target = root / 'target.private.json'
    ops.write_private(rollback, current)
    ops.write_private(target, candidate)
    configs = [json.loads(compose(project(environment), path, 'config', '--format', 'json')) for path in (rollback, target)]
    prior.validate_delta(*configs, images)
    return rollback, target


def verify_replacement(before, after):
    for key in ('Entrypoint', 'Cmd', 'User', 'WorkingDir', 'StopSignal'):
        assert before['Config'].get(key) == after['Config'].get(key), key
    assert ops.env_of(before) == ops.env_of(after)
    for key in ('Memory', 'MemorySwap', 'NanoCpus', 'PortBindings', 'RestartPolicy', 'LogConfig'):
        assert before['HostConfig'].get(key) == after['HostConfig'].get(key), key
    assert prior.normalized_binds(before['HostConfig'].get('Binds')) == prior.normalized_binds(after['HostConfig'].get('Binds'))
    def network_ips(row):
        return {key: value['IPAddress'] for key, value in row['NetworkSettings']['Networks'].items()}
    assert network_ips(before) == network_ips(after)


def deploy(environment, path, expected, *services):
    assert services and set(services) <= set(SERVICES)
    for key in services:
        compose(project(environment), path, 'up', '-d', '--no-deps', '--no-build', '--pull', 'never', key)
        assert i.inspect(f'{project(environment)}-{key}-1')['Image'] == expected[key]
        prior.prior.wait_health(url(environment))


def check_public_assets(environment):
    with urllib.request.urlopen(url(environment) + '/login', timeout=8) as response:
        assert response.read() == i.run(['docker', 'exec', f'{project(environment)}-nginx-1',
                                         'cat', '/usr/share/nginx/html/index.html'])


def api_for(environment, app):
    if environment == 'staging':
        api = accept.h.Api()
        accept.existing.login(api)
        return api, 18
    accept.h.API_BASE = url(environment) + '/api/v1'
    actor, role_id, role_code, _, organization = smoke.numeric_identity('cloud-db-1')
    assert (role_code, organization) == ('OWNER', 1)
    api = accept.h.Api()
    api.token = smoke.mint_token(ops.env_of(app['backend'])['JWT_SECRET'], actor, role_id, 2, organization, role_code)
    return api, 2


def read_rule(api, store):
    result = api.call(f'{RULE_PATH}?store_id={store}')
    assert result['store_id'] == store
    return result


def publish_rule(api, store, base, content, summary):
    current = read_rule(api, store)
    assert current['active_revision_id'] == base and current['draft_revision'] is None, 'Printing rules changed'
    validation = api.call(RULE_PATH + '/validate', 'POST', {'store_id': store, 'content': content})
    assert validation['valid']
    draft = api.call(RULE_PATH + '/draft', 'POST', {'store_id': store, 'content': content, 'summary': summary})
    assert draft['lifecycle_result'] == 'DRAFT_SAVED'
    published = api.call(RULE_PATH + '/publish', 'POST', {'store_id': store, 'revision_id': draft['id']})
    assert published['lifecycle_result'] == 'PUBLISHED'
    current = read_rule(api, store)
    assert current['active_revision_id'] == draft['id']
    assert current['active_revision']['fingerprint_sha256'] == validation['fingerprint_sha256']
    return current['active_revision']


def apply_rule(api, store, base):
    content = copy.deepcopy(base['content'])
    assert CHINATOWN_OVERRIDE not in content['conditional_overrides']
    content['conditional_overrides'].append(CHINATOWN_OVERRIDE)
    preview = {'store_id': store, 'item_sku': 'zha_jiang_noodle', 'item_name_zh': '炸酱面',
               'size_zh': '中碗', 'noodle_type_zh': '韭叶', 'spiciness_zh': '不辣'}
    before = api.call(RULE_PATH + '/preview', 'POST', {**preview, 'content': base['content']})
    after = api.call(RULE_PATH + '/preview', 'POST', {**preview, 'content': content})
    for field in ('grab_preview', 'hot_kitchen_preview'):
        assert '中炸' in before[field] and before[field].replace('中炸', '炸', 1) == after[field]
    assert before['frontdesk_receipt_preview'] == after['frontdesk_receipt_preview']
    return publish_rule(api, store, base['id'], content, 'Chinatown kitchen: omit regular size prefix for fried bean sauce noodles')


def historical(environment, ids, first, last, cutoff):
    return json.loads(sql(environment, (HERE / 'finish-historical-takeout.sql').read_text(), variables={
        'store_ids': ','.join(str(s) for s in ids), 'first_order_id': first, 'last_order_id': last, 'cutover': cutoff,
    }))


def stage_acceptance(api, store, root, baseline, release):
    check_public_assets('staging')
    context = api.call(f'/stores/{store}/context')
    assert context['code'] == 'CHINATOWN' and context['store_kind'] == 'VALIDATION_FIXTURE'
    assert api.call(f'/admin/printing?store_id={store}')['printing_mode'] == 'MOCK'
    catalog = api.call(f'/menu/catalog?store_id={store}')
    def noodle(catalog):
        return accept.one([(c, x) for c in catalog['categories'] for x in c['items']],
                          lambda entry: entry[1]['sku'] == 'zha_jiang_noodle', 'zha_jiang_noodle')
    category, item = noodle(catalog)
    if not any(o.get('option_group') == 'SIZE' for o in item['options']):
        api.call(f"/admin/menu/items/{item['id']}/size-configuration", 'PUT',
                 {'enabled_size_codes': ['size_regular'], 'default_size_code': 'size_regular'})
        catalog = api.call(f'/menu/catalog?store_id={store}')
        category, item = noodle(catalog)
    allowed = []
    for name in ('SIZE', 'NOODLE_TYPE', 'SPICY_LEVEL', 'SOUP_BASE'):
        candidates = [o for o in item['options'] if o.get('option_group') == name]
        if candidates:
            default = next((o for o in candidates if o.get('is_default')), candidates[0])
            allowed.append(accept.h.option_snapshot(default))
    assert any(o['option_code_snapshot'] == 'size_regular' for o in allowed)
    identity = 'READ_PERF_' + SHA[:12]
    line = {'menu_item_id': item['id'], 'item_name_snapshot_zh': item['name_zh'],
            'item_name_snapshot_en': item['name_en'], 'unit_price_snapshot': item['base_price'],
            'category_code_snapshot': category['code'], 'station_id_snapshot': item['station_id'],
            'item_sku_snapshot': item['sku'], 'item_type_snapshot': item['item_type'], 'quantity': 1,
            'combo_role': 'standalone', 'options': allowed}
    payload = {'client_order_id': identity, 'idempotency_key': identity, 'local_draft_id': identity,
               'store_id': store, 'organization_id': context['organization_id'], 'server_order_id': None,
               'order_type': 'pickup', 'pickup_no': identity, 'menu_revision': catalog['menu_revision'],
               'expected_subtotal_amount': str(accept.existing.line_amount(line)), 'items': [line]}
    original = api.call(f'/stores/{store}/orders/idempotent-submit', 'POST', payload)
    replay = api.call(f'/stores/{store}/orders/idempotent-submit', 'POST', payload)
    order_id = original['order_id']
    assert replay['order_id'] == order_id
    order = api.call(f'/orders/{order_id}')
    assert order['status'] == 'completed' and order['completed_at'] == order['submitted_at']
    assert order['store_id'] == store and order['kitchen_items']
    assert all(t['task_status'] == 'pending' for t in order['kitchen_items'])
    rows = api.call('/orders/reconciliation-statuses', 'POST', {'store_id': store, 'order_ids': [order_id]})
    assert rows == [{'id': order_id, 'status': 'completed'}]
    jobs = {}
    for _ in range(30):
        jobs = {job['receipt_type']: job for job in api.call(f'/orders/{order_id}/print-jobs')}
        if jobs and all(j['status'] == 'PRINTED' for j in jobs.values()):
            break
        time.sleep(.5)
    assert 'GRAB' in jobs and 'FRONTDESK_RECEIPT' in jobs
    assert all(j['status'] == 'PRINTED' for j in jobs.values())
    noodle = jobs['GRAB']['rendered_text_snapshot']
    assert '炸' in noodle and '中炸' not in noodle
    assert jobs['GRAB']['printing_rule_revision_id'] == release['id']
    ops.write_private(root / 'print-preview.json', {
        module: job['rendered_text_snapshot'] for module, job in jobs.items()})
    fixture = json.loads(sql('staging', f"""select json_build_object('id', min(o.id), 'cutoff', localtimestamp)
        from orders o where o.store_id={store} and o.order_type='pickup' and o.external_source is null
        and o.status in ('submitted','preparing','ready') and o.completed_at is null
        and o.submitted_at < date_trunc('day', localtimestamp)"""))
    assert fixture['id'] is not None, 'Missing isolated historical fixture'
    first = int(fixture['id'])
    completed = historical('staging', [store], first, first, fixture['cutoff'])
    assert completed['completed'] == 1
    assert historical('staging', [store], first, first, fixture['cutoff'])['completed'] == 0
    assert api.call(f'/orders/{first}')['status'] == 'completed'
    return {'order_id': order_id, 'replay_same_order': True, 'order_status': order['status'],
            'historical_fixture': first, 'historical_result': completed,
            'print_modules': sorted(jobs), 'printing_revision': release['id'],
            'printing_base_revision': baseline['id'], 'reconciliation': 'PASS'}


def stage():
    root = STAGING / ('pos-read-release-' + SHA)
    reused = root.exists()
    if reused:
        assert root.resolve() == root and root.stat().st_uid == os.getuid() and root.stat().st_mode & 0o777 == 0o700
        assert not (root / 'accepted.json').exists()
        for name in ('backend-build.private.log', 'nginx-build.private.log', 'builder-remove.private.log'):
            ops.private_file(root / name)
    else:
        root.mkdir(mode=0o700)
    resource_before = resources()
    before = runtime('staging')
    prod = {name: i.fingerprint(name) for name in i.PROD}
    dbs = {env: i.fingerprint(database(env)[0]) for env in ('staging', 'production')}
    old_ledgers = {env: ledger(env) for env in dbs}
    assert old_ledgers['production'][-1] == V41 and all(ready_indexes(e) for e in dbs)
    expected_ledger = old_ledgers['production'] + [V42]
    assert old_ledgers['staging'] in (old_ledgers['production'], expected_ledger)
    if not reused:
        assert SHA == RUNNER_SHA, 'Build requires the exact clean application checkout'
        p.build_images(STAGING / 'releases' / SHA, SHA, root)
    images = {key: i.inspect('restaurant-pos-' + folder + ':staging-' + SHA)['Id']
              for key, folder in zip(SERVICES, ('backend', 'frontend'))}
    check_image_labels(images)
    rollback, target = config_paths('staging', root, images, before)
    earlier = {k: v['Image'] for k, v in before.items()}
    base = published = None
    api, store = api_for('staging', before)
    try:
        current = read_rule(api, store)
        assert current['draft_revision'] is None
        base = current['active_revision']
        resources()
        deploy('staging', target, images, *SERVICES)
        after = runtime('staging', SHA)
        for key in SERVICES:
            verify_replacement(before[key], after[key])
        assert ledger('staging') == expected_ledger
        published = apply_rule(api, store, base)
        result = stage_acceptance(api, store, root, base, published)
        assert {name: i.fingerprint(name) for name in i.PROD} == prod
        assert ledger('production') == old_ledgers['production']
        assert all(i.fingerprint(database(e)[0]) == dbs[e] for e in dbs)
        record = {'result': 'PASS', 'sha': SHA, 'runner_sha': RUNNER_SHA, 'images': images, 'ledger': ledger('staging'),
                  'production_unchanged': True, 'acceptance': result,
                  'resources_before': resource_before, 'resources_after': resources(gate=False)}
        ops.write_private(root / 'accepted.json', record)
        print(json.dumps(record), flush=True)
    except Exception:
        if published is not None:
            publish_rule(api, store, published['id'], base['content'], 'Restore prior Staging printing rules')
        deploy('staging', rollback, earlier, *SERVICES)
        raise
    finally:
        api.logout()


def check_image_labels(images):
    assert set(images) == set(SERVICES)
    assert all(i.inspect(image)['Config']['Labels']['org.opencontainers.image.revision'] == SHA
               for image in images.values())


def quiet_production():
    assert sql('production', """select (
        exists(select from print_jobs where status in ('PENDING','CLAIMED')
               or (status='PRINTING' and claim_expires_at > localtimestamp))
        or exists(select from order_dispatch_outbox where status in ('PENDING','PROCESSING'))
        or exists(select from uber_eats_events where status in ('PENDING','PROCESSING'))
        or exists(select from uber_eats_orders where next_attempt_at <= now() and status in
          ('ACCEPTING','DENYING','UBER_ACCEPTED','LOCAL_FAILED','WAITING_FOR_ACCEPTANCE','WAITING_FOR_RELEASE',
           'MIRROR_READY','MIRROR_LOCAL_FAILED','RELEASED_MAPPING_REQUIRED'))
        or exists(select from orders where submitted_at > localtimestamp - interval '2 minutes')
        )::text""") == 'false', 'Production order, Uber or printing queue is active'


def production_smoke(api):
    for store, code in ((1, '4483_R_SAINT_DENIS'), (2, 'CHINATOWN'), (3, 'ST_CATHERINE')):
        profile = api.call(f'/stores/{store}/context')
        assert profile['code'] == code
    for store in (1, 3):
        inbox = api.call(f'/stores/{store}/integrations/uber-eats/orders')
        assert isinstance(inbox, list)
    catalog = api.call('/menu/catalog?store_id=2')
    assert any(category['code'] == 'CATEGORY_ADD_ON' for category in catalog['categories'])


def backup_production(root):
    path = root / 'production-before.dump'
    with path.open('xb') as output:
        subprocess.run(['docker', 'exec', 'cloud-db-1', 'sh', '-eu', '-c',
                        'exec pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
                       stdout=output, check=True, timeout=180)
        output.flush()
        os.fsync(output.fileno())
    for options in (['--list'], ['--exit-on-error', '--file=/dev/null']):
        with path.open('rb') as data:
            result = i.run(['docker', 'exec', '-i', 'cloud-db-1', 'pg_restore', *options], stdin=data)
        if options == ['--list']:
            assert all(b'public ' + name in result for name in (
                b'orders', b'print_jobs', b'flyway_schema_history', b'printing_display_rule_revisions', b'uber_eats_orders'))
    value = {'sha256': digest(path), 'size_bytes': path.stat().st_size, 'backup_readback': 'PASS'}
    ops.write_private(root / 'backup.json', value)
    return value


def github(path):
    request = urllib.request.Request('https://api.github.com/repos/Z1linXu/Restaurant_System' + path,
                                     headers={'Accept': 'application/vnd.github+json'})
    with urllib.request.urlopen(request, timeout=10) as response:
        return json.load(response)


def stage_evidence():
    return ops.private_file(STAGING / ('pos-read-release-' + SHA) / 'accepted.json')


def freeze():
    record = stage_evidence()
    accepted = json.loads(record.read_text())
    assert accepted['result'] == 'PASS' and accepted['sha'] == SHA and accepted['production_unchanged']
    assert ledger('staging') == accepted['ledger'] and ledger('production') + [V42] == accepted['ledger']
    before = runtime('production')
    check_image_labels(accepted['images'])
    api, store = api_for('production', before)
    current = read_rule(api, store)
    assert current['draft_revision'] is None and current['active_revision_id'] is not None
    root = PRODUCTION / ('pos-read-release-' + SHA)
    root.mkdir(mode=0o700)
    record_path = root / 'manifest.json'
    manifest = {'sha': SHA, 'runner_sha': RUNNER_SHA, 'agent6': 'ACCEPT', 'tests': 'PASS', 'not_before': GO_LIVE.isoformat(),
                'window_ends': WINDOW_END.isoformat(), 'store_identity': STORE_IDENTITY,
                'images': accepted['images'], 'staging_acceptance_sha256': digest(record),
                'production_fingerprint': {name: i.fingerprint(name) for name in i.PROD},
                'printing_base_revision': current['active_revision_id'],
                'printing_base_fingerprint': current['active_revision']['fingerprint_sha256'],
                'historical_sql_sha256': digest(HERE / 'finish-historical-takeout.sql')}
    ops.write_private(record_path, manifest)
    print(json.dumps({'manifest': str(record_path), 'manifest_sha256': digest(record_path),
                      'source_sha': SHA, 'runner_sha': RUNNER_SHA, 'images': accepted['images'], 'not_before': GO_LIVE.isoformat()}), flush=True)


def prod_preflight(manifest):
    assert (manifest['sha'], manifest['runner_sha'], manifest['agent6']) == (SHA, RUNNER_SHA, 'ACCEPT')
    assert manifest['tests'] == 'PASS'
    assert (manifest['not_before'], manifest['window_ends']) == (GO_LIVE.isoformat(), WINDOW_END.isoformat())
    assert digest(HERE / 'finish-historical-takeout.sql') == manifest['historical_sql_sha256']
    accepted_file = stage_evidence()
    assert digest(accepted_file) == manifest['staging_acceptance_sha256']
    accepted = json.loads(accepted_file.read_text())
    assert accepted['result'] == 'PASS' and accepted['sha'] == SHA and accepted['images'] == manifest['images']
    check_image_labels(manifest['images'])
    active_stage = runtime('staging', SHA)
    assert all(active_stage[key]['Image'] == manifest['images'][key] for key in SERVICES)
    assert ledger('staging') == accepted['ledger']
    pr = github(f'/pulls/{PR}')
    main = github('/commits/main')
    assert pr['head']['sha'] == RUNNER_SHA and pr['merged'] and pr['merge_commit_sha'] == main['sha']
    assert [parent['sha'] for parent in main['parents']] == [MAIN_BASE, RUNNER_SHA]
    assert main['commit']['tree']['sha'] == i.run(['git', '-C', str(HERE.parents[2]), 'rev-parse', 'HEAD^{tree}']).decode().strip()
    before = runtime('production')
    fingerprint = {name: i.fingerprint(name) for name in i.PROD}
    assert fingerprint == manifest['production_fingerprint']
    before_ledger = ledger('production')
    assert before_ledger[-1] == V41 and before_ledger + [V42] == accepted['ledger']
    assert ready_indexes('production')
    assert sql('production', """select string_agg(id||':'||code, ',' order by id) from stores
        where id in (1,2,3) and status='active' and lifecycle_status='ACTIVE' and store_kind='BUSINESS'""") == manifest['store_identity']
    i.health(url('production'))
    return before, before_ledger, main['sha']


def execute(manifest_path, manifest_digest):
    assert GO_LIVE <= datetime.now(timezone.utc) < WINDOW_END, 'Outside authorized Toronto release window'
    assert digest(ops.private_file(manifest_path)) == manifest_digest
    root = manifest_path.parent
    assert root == PRODUCTION / ('pos-read-release-' + SHA)
    manifest = json.loads(manifest_path.read_text())
    assert not (root / 'started.json').exists(), 'This operation was already started'
    before, before_ledger, merge_sha = prod_preflight(manifest)
    resources_before = resources()
    quiet_production()
    backup = backup_production(root)
    _, target = config_paths('production', root, manifest['images'], before)
    api, store = api_for('production', before)
    current = read_rule(api, store)
    assert current['draft_revision'] is None and current['active_revision_id'] == manifest['printing_base_revision']
    base = current['active_revision']
    assert base['fingerprint_sha256'] == manifest['printing_base_fingerprint']
    quiet_production()
    ops.write_private(root / 'started.json', {'sha': SHA, 'started_at': datetime.now(timezone.utc).isoformat()})
    published = None
    data_attempted = False
    try:
        for key in SERVICES:
            deploy('production', target, manifest['images'], key)
        assert ledger('production') == before_ledger + [V42] and ready_indexes('production')
        after = runtime('production', SHA)
        for key in SERVICES:
            verify_replacement(before[key], after[key])
        assert i.fingerprint('cloud-db-1') == manifest['production_fingerprint']['cloud-db-1']
        check_public_assets('production')
        api, store = api_for('production', after)
        production_smoke(api)
        published = apply_rule(api, store, base)
        cutoff = json.loads(sql('production', "select json_build_object('at',localtimestamp,'id',max(id)) from orders"))
        ops.write_private(root / 'historical-cutoff.json', cutoff)
        data_attempted = True
        result = historical('production', [1, 2, 3], 1, int(cutoff['id']), cutoff['at'])
        ops.write_private(root / 'historical-result.json', result)
        ops.write_private(PRODUCTION / 'current.compose.json', json.loads(target.read_text()))
        ops.write_private(PRODUCTION / 'release.json', {'source_sha': SHA, 'release_dir': str(root), 'compose': 'current.compose.json'})
        i.health(url('production'))
        ops.write_private(root / 'result.json', {'result': 'PASS', 'sha': SHA, 'merge_sha': merge_sha,
            'images': manifest['images'], 'health': 'UP', 'flyway': V42, 'printing_revision': published['id'],
            'historical_orders': result, 'backup': backup, 'resources_before': resources_before,
            'resources_after': resources(gate=False), 'deployed_at': datetime.now(timezone.utc).isoformat()})
    except Exception:
        # The new backend may have accepted a completed takeout with live
        # fulfillment, even before health or the historical task returns.
        # Require live-state/audit readback before compensation or rollback.
        ops.write_private(root / 'release-needs-readback.json', {'sha': SHA, 'historical_attempted': data_attempted,
            'printing_revision': published['id'] if published else None})
        raise


if __name__ == '__main__':
    assert __debug__ and len(sys.argv) in (3, 5)
    command, SHA = sys.argv[1:3]
    assert re.fullmatch('[0-9a-f]{40}', SHA)
    RUNNER_SHA = HERE.parents[2].name
    assert re.fullmatch('[0-9a-f]{40}', RUNNER_SHA)
    assert HERE == STAGING / 'releases' / RUNNER_SHA / 'deployment/cloud/pos-read-performance'
    git = ['git', '-C', str(HERE.parents[2])]
    assert i.run(git + ['rev-parse', 'HEAD']).decode().strip() == RUNNER_SHA
    assert not i.run(git + ['status', '--porcelain'])
    i.run(git + ['merge-base', '--is-ancestor', SHA, RUNNER_SHA])
    i.run(git + ['diff', '--quiet', SHA, RUNNER_SHA, '--', 'backend', 'frontend'])
    with ops.operation_locks():
        if command == 'stage':
            stage()
        elif command == 'freeze':
            freeze()
        else:
            assert command == 'execute' and len(sys.argv) == 5
            execute(Path(sys.argv[3]), sys.argv[4])
