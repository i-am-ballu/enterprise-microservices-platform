"""Opt-in, local-only scenario. No user-configurable target, SQL fixtures or shared accounts."""
import configparser
import getpass
import hashlib
import http.client
import http.server
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import select
import signal
import socket
import subprocess as sp
import sys
import tempfile
import threading
import time
import uuid
import warnings
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
API = ROOT / 'backend/resolveai-api'
UI = ROOT / 'frontend/angular-app'
BIN = Path('/usr/local/mysql/bin')
DB = 'resolveai718'
URL = 'jdbc:mysql://127.0.0.1:13318/' + DB + '?connectionTimeZone=UTC'
HOST = '127.0.0.1'
ENV = dict(HOME=str(Path.home()), PATH='/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin',
           LANG='en_US.UTF-8', NG_CLI_ANALYTICS='false', TZ='UTC')
COUNTS = dict(app_user=4, role=3, user_role=4, supplier=2, product=2, purchase_order=2,
              purchase_order_line=2, supplier_confirmation=2, goods_receipt_note=2,
              goods_receipt_line=2, procurement_invoice=2, procurement_invoice_line=2,
              production_requirement=2, inventory_snapshot=2, business_case=2,
              delivery_incident=2, evidence_reference=10, audit_event=6,
              warehouse_receipt_review=0, flyway_schema_history=14)


def require(condition, label):
    if not condition:
        raise RuntimeError(label)


def sha(file):
    return hashlib.sha256(file.read_bytes()).hexdigest()


def build_ui(directory):
    # Build a private copy with the API provider pointing exclusively at the simulation.
    directory.mkdir()
    for name in ['angular.json', 'package.json', 'tsconfig.json', 'tsconfig.app.json']:
        shutil.copyfile(UI / name, directory / name)
    for name in ['src', 'public']:
        shutil.copytree(UI / name, directory / name)
    (directory / 'node_modules').symlink_to(UI / 'node_modules')
    provider = directory / 'src/app/core/api.ts'
    text = provider.read_text()
    require(text.count('http://127.0.0.1:8080') == 1, 'API provider')
    provider.write_text(text.replace('http://127.0.0.1:8080', 'http://127.0.0.1:18080'))
    sp.run(['node_modules/.bin/ng', 'build'], cwd=directory, env=ENV, check=True, timeout=180)
    out = directory / 'dist/enterprise-frontend/browser'
    scripts = ''.join(file.read_text() for file in out.glob('*.js'))
    require(':18080' in scripts and '127.0.0.1:8080' not in scripts, 'Angular isolation')
    require((out / 'index.csr.html').is_file(), 'CSR entry')
    return out


class DemoUI(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        if self.headers.get('Host') != '127.0.0.1:4218':
            return self.send_error(403)
        path = self.path.partition('?')[0]
        if path in ['/', '/login', '/dashboard', '/incidents', '/access-denied'] or path.startswith('/incidents/'):
            self.path = '/index.csr.html'
        return super().do_GET()

    def end_headers(self):
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Content-Security-Policy', "connect-src 'self' http://127.0.0.1:18080")
        super().end_headers()


def request(path, token=None, payload=None, expected=200, port=18080):
    conn = http.client.HTTPConnection(HOST, port, timeout=10)
    try:
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        conn.request('POST' if payload else 'GET', path, json.dumps(payload) if payload else None, headers)
        response = conn.getresponse()
        require(response.status == expected, path + ' HTTP ' + str(response.status))
        return json.loads(response.read())
    finally:
        conn.close()


def account(label, secret):
    username = 'sim.' + label
    token = request('/api/auth/login', payload=dict(username=username, password=secret))['accessToken']
    user = request('/api/auth/me', token)
    require(user['username'] == username and user['roles'] == ['PROCUREMENT_EXECUTIVE'], 'identity')
    listing = request('/api/incidents?page=0&size=20', token)
    require(len(listing['items']) == 1 and not listing['hasNext'], 'creator filtering')
    row = listing['items'][0]
    require(row['simulated'] is True and row['status'] == 'OPEN', 'simulation')
    return token, row['incidentId']


def verify_resources(token, owned, foreign, completed):
    base = '/api/incidents/'
    views = {}
    for suffix in ['', '/evidence', '/discrepancy', '/impact', '/investigation', '/audit']:
        views[suffix] = request(base + owned + suffix, token)
        hidden = request(base + foreign + suffix, token, expected=404)
        require(hidden['error'] == 'INCIDENT_NOT_FOUND', 'foreign incident redaction')
    detail = views['']
    require(detail['incident']['incidentId'] == owned and detail['incident']['status'] == 'OPEN'
            and detail['evidenceCount'] == 5, 'open incident')
    for key, view in views.items():
        ctx = view if key == '/investigation' else view['context']
        require(ctx['incidentId'] == owned and ctx['simulated'] is True, 'resource identity')
    d = views['/discrepancy']
    require(d['ordered'] == d['claimed'] == '1000.0000' and d['partialDelivery'] is (not completed)
            and d['received'] == ('1000.0000' if completed else '700.0000')
            and d['outstanding'] == ('0.0000' if completed else '300.0000'), 'delivery position')
    impact = views['/impact']
    require(impact['operationalStatus'] == 'UNKNOWN' and impact['invoiceQuantity'] == '1000.0000'
            and impact['balances'][0]['value'] == '700.0000'
            and impact['requirements'][0]['value'] == '900.0000', 'independent inputs')
    if completed:
        require('STOCK_PREDATES_RECEIPT' in impact['reasons'] and impact.get('simulation') is None, 'stale inventory')
    else:
        require(impact['simulation']['potentialShortage'] == '200.0000'
                and len(impact['simulation']['assumptions']) == 3, 'conditional simulation')
    codes = [f['code'] for f in views['/investigation']['findings']]
    require('INCIDENT_RECORDED' in codes and 'UNKNOWN' == views['/investigation']['operationalStatus']
            and (completed or 'PARTIAL_DELIVERY' in codes), 'investigation')
    evidence = views['/evidence']['items']
    audit = views['/audit']['items']
    require(len({e['evidenceId'] for e in evidence}) == 5 and all(e['simulated'] for e in evidence), 'evidence')
    require([a['action'] for a in audit] == ['BUSINESS_CASE_CREATED', 'DELIVERY_INCIDENT_CREATED',
                                             'INCIDENT_EVIDENCE_CORRELATED'], 'creation audit')
    return detail['incident'], evidence, audit


def wait_for(predicate, child, label, seconds=120):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        require(child.poll() is None, label + ' child exited')
        if predicate():
            return
        time.sleep(.2)
    raise RuntimeError(label + ' timeout')


def free(port):
    with socket.socket() as sock:
        return sock.connect_ex((HOST, port)) != 0


def listener(pid, port):
    lines = sp.check_output(['netstat', '-anv', '-p', 'tcp'], env=ENV, text=True).splitlines()
    matches = [line.split() for line in lines if 'LISTEN' in line and line.split()[3].endswith('.' + str(port))]
    require(len(matches) == 1 and matches[0][3] == HOST + '.' + str(port) and int(matches[0][10]) == pid,
            'listener ' + str(port))


INSERT_TABLES = set(COUNTS) - {'role', 'warehouse_receipt_review', 'flyway_schema_history'}
UPDATE_TABLES = {'goods_receipt_note', 'purchase_order', 'delivery_incident'}
LOCK_READS = (
    "SELECT u.user_id FROM app_user u JOIN user_role ur ON ur.user_id=u.user_id JOIN `role` r ON r.role_id=ur.role_id WHERE u.user_id=1 AND u.active=1 AND r.role_code='PROCUREMENT_EXECUTIVE' FOR SHARE",
    'SELECT grn_id,recorded_by_user_id FROM goods_receipt_note FORCE INDEX (idx_grn_order_supplier) WHERE purchase_order_id=1 ORDER BY supplier_id,grn_id FOR UPDATE',
    'SELECT supplier_id FROM purchase_order WHERE purchase_order_id=1 FOR UPDATE',
    'SELECT is_simulated FROM supplier WHERE supplier_id=1 FOR SHARE',
    'SELECT po_line_id FROM purchase_order_line FORCE INDEX (uq_po_line_order_number) WHERE purchase_order_id=1 FOR SHARE',
    'SELECT p.is_simulated FROM purchase_order_line l JOIN product p ON p.product_id=l.product_id WHERE l.purchase_order_id=1 FOR SHARE',
    'SELECT confirmed_quantity FROM supplier_confirmation FORCE INDEX (idx_confirmation_order_supplier) WHERE purchase_order_id=1 FOR SHARE',
    'SELECT received_quantity FROM goods_receipt_line FORCE INDEX (idx_grn_line_header_order) WHERE grn_id=1 FOR SHARE',
    'SELECT reviewed_by_user_id FROM warehouse_receipt_review FORCE INDEX (uq_receipt_review_grn_revision) WHERE grn_id=1 FOR SHARE',
    'SELECT delivery_incident_id FROM delivery_incident FORCE INDEX (idx_delivery_incident_order) WHERE purchase_order_id=1 FOR UPDATE',
)


def validate_grants(rows):
    expected = {'*.*': {'USAGE'}, DB+'.*': {'SELECT'}}
    for name in INSERT_TABLES:
        expected[DB+'.'+name] = {'INSERT'} | ({'UPDATE'} if name in UPDATE_TABLES else set())
    actual = {}
    for line in rows.splitlines():
        match = re.fullmatch(r'GRANT ([A-Z, ]+) ON ([a-z0-9_*.]+) TO scenario_app@127\.0\.0\.1',
                             line.replace(chr(96), '').replace("'", ''))
        require(match and match[2] not in actual, 'unexpected runtime grant')
        actual[match[2]] = set(match[1].split(', '))
    require(actual == expected, 'runtime grant mismatch')


def diagnostics(log):
    text = log.read_text(errors='replace')
    names = sorted(set(re.findall(r'\b[A-Z][a-zA-Z0-9]*(?:Exception|Error)\b', text)))
    denied = sorted(table for table in COUNTS if "command denied" in text and
                    re.search(r"command denied[^\n]*for table [\x27\x60]" + table + r"[\x27\x60]", text))
    return 'EXCEPTION_TYPES ' + ','.join(names[:12]) + ' DENIED_TABLES ' + ','.join(denied)


class Disposable:
    def __init__(self, directory):
        self.d = directory
        self.sock = directory / 'mysql.sock'
        self.pid = directory / 'mysql.pid'
        self.cnf = directory / 'admin.cnf'
        self.env = dict(ENV, HOME=str(directory), MYSQL_HISTFILE='/dev/null')
        self.proc = None
        self.runtime = secrets.token_hex(30)
        self.migration = secrets.token_hex(30)

    def admin(self, sql):
        self.identity()
        result = sp.run([BIN / 'mysql', '--defaults-file=' + str(self.cnf), '--no-login-paths',
                         '--protocol=socket', '--socket=' + str(self.sock), '--skip-reconnect', '-N', '-B'],
                        input=sql, text=True, capture_output=True, check=True, timeout=20, env=self.env)
        return result.stdout.strip()

    def identity(self):
        require(self.proc.poll() is None and self.pid.read_text().strip() == str(self.proc.pid)
                and self.sock.is_socket() and not self.sock.is_symlink()
                and self.d.resolve() == self.d and self.d.stat().st_uid == os.getuid(), 'private MySQL identity')

    def verify(self):
        listener(self.proc.pid, 13318)
        result = self.admin('SELECT @@server_uuid,@@port,@@datadir,@@socket,@@foreign_key_checks,'
                            '@@innodb_native_foreign_keys,@@time_zone,CURRENT_USER()')
        require(result.split('\t') == [self.uid, '13318', str(self.d / 'data') + '/', str(self.sock),
                                      '1', '0', '+00:00', 'root@localhost'], 'server identity')

    def start(self):
        require('26.7.0' in sp.check_output([BIN / 'mysqld', '--no-defaults', '--version'], text=True), 'version')
        for name in ['data', 'tmp', 'files']:
            (self.d / name).mkdir()
        cmd = [BIN / 'mysqld', '--no-defaults', '--basedir=/usr/local/mysql', '--datadir='+str(self.d/'data'),
               '--socket='+str(self.sock), '--pid-file='+str(self.pid), '--log-error='+str(self.d/'server.log'),
               '--tmpdir='+str(self.d/'tmp'), '--secure-file-priv='+str(self.d/'files'), '--bind-address='+HOST,
               '--port=13318', '--mysqlx=OFF', '--skip-log-bin', '--performance-schema=ON',
               '--innodb-native-foreign-keys=OFF', '--default-time-zone=+00:00', '--skip-name-resolve',
               '--skip-replica-start']
        opts = dict(cwd=self.d, env=self.env, stdout=sp.DEVNULL, stderr=sp.DEVNULL)
        sp.run(cmd + ['--initialize-insecure'], check=True, timeout=120, **opts)
        root = secrets.token_hex(32)
        self.cnf.write_text('[client]\nuser=root\npassword=' + root + '\n')
        init = self.d / 'bootstrap.sql'
        init.write_text("ALTER USER 'root'@'localhost' IDENTIFIED BY '" + root + "';\n")
        self.proc = sp.Popen(cmd + ['--init-file=' + str(init)], **opts)
        wait_for(lambda: self.pid.exists() and self.sock.is_socket() and not free(13318), self.proc, 'MySQL')
        cfg = configparser.ConfigParser()
        cfg.read(self.d / 'data/auto.cnf')
        self.uid = str(uuid.UUID(cfg['auto']['server-uuid']))
        self.verify()
        require(self.uid != 'e03c7d22-05ea-11f2-9771-bf2a946a556b', 'reused failed server UUID')
        init.unlink()
        self.admin(f"""CREATE DATABASE {DB} CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
            CREATE USER 'scenario_migrate'@'127.0.0.1' IDENTIFIED BY '{self.migration}';
            GRANT SELECT, CREATE, REFERENCES, ALTER, INDEX, INSERT ON {DB}.*
              TO 'scenario_migrate'@'127.0.0.1';
            GRANT CREATE, UPDATE ON {DB}.flyway_schema_history
              TO 'scenario_migrate'@'127.0.0.1';""")

    def grant_runtime(self):
        self.verify()
        require(self.admin(f"SELECT COUNT(*),SUM(success),MAX(IF(version='14',checksum,NULL)) FROM "
                           f"{DB}.flyway_schema_history") == '14\t14\t-1260514716', 'Flyway history')
        acct = "'scenario_app'@'127.0.0.1'"
        statements = [f"ALTER USER 'scenario_migrate'@'127.0.0.1' ACCOUNT LOCK",
                      f"CREATE USER {acct} IDENTIFIED BY '{self.runtime}'", f'GRANT SELECT ON {DB}.* TO {acct}']
        for table in sorted(INSERT_TABLES):
            statements.append(f'GRANT INSERT ON {DB}.`{table}` TO {acct}')
        for table in sorted(UPDATE_TABLES):
            statements.append(f'GRANT UPDATE ON {DB}.{table} TO {acct}')
        self.admin(';\n'.join(statements))
        validate_grants(self.admin(f'SHOW GRANTS FOR {acct}'))
        for table in COUNTS:
            count = {'role': 3, 'flyway_schema_history': 14}.get(table, 0)
            require(self.admin(f'SELECT COUNT(*) FROM {DB}.`{table}`') == str(count), 'pre-fixture '+table)
        self.probe_reads()
        self.verify()
        validate_grants(self.admin(f'SHOW GRANTS FOR {acct}'))

    def probe_reads(self):
        # Real production query shapes on empty fixture tables. No synthetic inserts.
        sql = ['SELECT @@server_uuid,@@port,DATABASE(),CURRENT_USER(),CURRENT_ROLE(),@@foreign_key_checks',
               'START TRANSACTION']
        expected = [self.uid+'\t13318\t'+DB+'\tscenario_app@127.0.0.1\tNONE\t1']
        for index, query in enumerate(LOCK_READS):
            marker = 'LOCK_OK_'+str(index)
            sql.extend([query, f"SELECT '{marker}'"])
            expected.append(marker)
        sql.extend(['ROLLBACK', "SELECT 'DONE'"])
        with tempfile.NamedTemporaryFile(mode='w', dir=self.d) as config:
            config.write('[client]\nuser=scenario_app\npassword='+self.runtime+'\n')
            config.flush()
            result = sp.run([BIN/'mysql', '--defaults-file='+config.name, '--no-login-paths',
                             '--protocol=TCP', '--host='+HOST, '--port=13318', '--database='+DB,
                             '--skip-reconnect', '--connect-timeout=4', '-N', '-B'],
                            input=';\n'.join(sql)+';\n', text=True, capture_output=True,
                            timeout=20, env=self.env)
        require(result.returncode == 0 and result.stdout.splitlines() == expected+['DONE'],
                'runtime locking read gate, completed '+str(result.stdout.count('LOCK_OK_')))

    def reconcile(self, completed):
        self.verify()
        expected = dict(COUNTS)
        if completed:
            expected.update(goods_receipt_note=3, goods_receipt_line=3)
        require(self.admin(f"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='{DB}'") == '20',
                'table inventory')
        for table, count in expected.items():
            require(self.admin(f'SELECT COUNT(*) FROM {DB}.`{table}`') == str(count), 'count ' + table)
        require(self.admin(f"""SELECT SUM(constraint_type='FOREIGN KEY'),
          SUM(constraint_type='CHECK' AND enforced='YES') FROM information_schema.table_constraints
          WHERE constraint_schema='{DB}'""") == '32\t100', 'constraints')
        keys = self.admin(f"""SELECT table_name, referenced_table_name, constraint_name,
            column_name, referenced_column_name FROM information_schema.key_column_usage
            WHERE table_schema='{DB}' AND referenced_table_schema='{DB}'
            ORDER BY constraint_name, ordinal_position""")
        joins = {}
        for row in keys.splitlines():
            child, parent, constraint, col, ref = row.split('\t')
            require(child in expected and parent in expected and all(v.replace('_','').isalnum() for v in (col, ref)),
                    'unexpected FK metadata')
            joins.setdefault((child, parent, constraint), []).append((col, ref))
        require(len(joins) == 32, 'FK inventory')
        for (child, parent, constraint), columns in joins.items():
            link = ' AND '.join(f'c.`{col}`=p.`{ref}`' for col, ref in columns)
            present = ' AND '.join(f'c.`{col}` IS NOT NULL' for col, _ in columns)
            require(self.admin(f'SELECT COUNT(*) FROM {DB}.`{child}` c WHERE {present} AND NOT EXISTS '
                               f'(SELECT 1 FROM {DB}.`{parent}` p WHERE {link})') == '0', 'orphan ' + constraint)
        require(self.admin(f"""SELECT COUNT(*) FROM (SELECT business_case_id FROM {DB}.audit_event
            GROUP BY business_case_id HAVING COUNT(*)=3 AND COUNT(DISTINCT correlation_id)=1
            AND COUNT(DISTINCT actor_user_id)=1) checks718""") == '2', 'per-case correlation')
        require(self.admin(f"""SELECT COUNT(DISTINCT correlation_id), COUNT(DISTINCT actor_user_id),
          SUM(outcome='SUCCESS') FROM {DB}.audit_event""") == '2\t2\t6', 'audit groups')

    def shutdown(self):
        self.verify()
        sp.run([BIN/'mysqladmin', '--defaults-file='+str(self.cnf), '--no-login-paths',
                '--protocol=socket', '--socket='+str(self.sock), 'shutdown'],
               env=self.env, check=True, timeout=60, capture_output=True)
        require(self.proc.wait(timeout=45) == 0 and free(13318), 'disposable shutdown')


def browser(first, owned, completed):
    sp.run(['/usr/local/bin/node', ROOT/'tools/scenario718-browser.mjs'],
           input=json.dumps(dict(password=first, owned=owned, completed=completed)),
           env=ENV, text=True, timeout=100, check=True)


def postman(directory, owned, foreign):
    source = json.loads((ROOT/'docs/postman/incident-reads.postman_collection.json').read_text())
    source['info']['name'] = 'ResolveAI 7.18 isolated simulation'
    source['info']['description'] = 'Disposable only. Use a fresh local Vault entry sim718-owner-token.'
    source['variable'] = [dict(key='incidentId', value=owned), dict(key='foreignIncidentId', value=foreign)]
    source['item'] = [source['item'][i] for i in (1, 2, 3, 4, 5, 6, 9)]
    for number, item in enumerate(source['item'], 17):
        req = item['request']
        require(req['method'] == 'GET' and req['url'].startswith('http://127.0.0.1:8080/api/incidents/'),
                'Postman target')
        req['url'] = req['url'].replace(':8080/', ':18080/')
        item['name'] = 'INC-' + str(number) + ' ' + item['name']
        for header in req['header']:
            if header['key'] == 'Authorization':
                header['value'] = 'Bearer {{vault:sim718-owner-token}}'
    target = directory/'isolated.postman_collection.json'
    target.write_text(json.dumps(source, indent=2))
    print('Import temporary collection:', target)


def checkpoint(prompt, expected):
    print(prompt+' ['+expected+'] ', end='', flush=True)
    require(select.select([sys.stdin], [], [], 900)[0], 'operator window expired')
    require(sys.stdin.readline().strip() == expected, 'operator stopped')


def execute(d, record, ui_builder):
    for port in (13318, 18080, 4218):
        require(free(port), 'port in use '+str(port))
    require(sys.stdin.isatty(), 'interactive terminal required')
    warnings.simplefilter('error', getpass.GetPassWarning)
    first, second = [getpass.getpass('New disposable-only password for sim.'+name+' (12-20 ASCII): ')
                     for name in ['owner', 'other']]
    require(first != second and all(12 <= len(v) <= 20 and v.isascii() and v.isprintable() and ' ' not in v
                                    for v in [first, second]), 'distinct disposable passwords')
    checkpoint('Create fresh isolated simulation only', 'SIMULATE_718')
    require((Path('/Applications/Google Chrome.app/Contents/MacOS/Google Chrome')).is_file(), 'Chrome')
    sp.run(['/usr/local/bin/node', ROOT/'tools/scenario718-browser.mjs','selftest'], env=ENV, check=True)
    out = ui_builder(d/'ui')
    server = http.server.ThreadingHTTPServer((HOST, 4218), lambda *args: DemoUI(*args, directory=str(out)))
    db = Disposable(d)
    child = None
    serving = False
    try:
        db.start()
        record('ISOLATED_MYSQL_OK ' + db.uid)
        java = sp.check_output(['/usr/libexec/java_home', '-v', '21'], text=True).strip()
        env = dict(ENV, JAVA_HOME=java, PATH=java+'/bin:'+ENV['PATH'], DB_URL=URL, DB_USERNAME='scenario_app',
                   DB_PASSWORD=db.runtime, SIM_MIGRATION=db.migration, SIM_UUID=db.uid, SIM_DIR=str(d),
                   SIM_AUTH='SIMULATE_718', SIM_FIRST=first, SIM_SECOND=second)
        with (d/'maven.log').open('xb') as output:
            child = sp.Popen(['./mvnw', '-o', '-Dtest=IsolatedScenarioIT', 'test'], cwd=API, env=env,
                             stdout=output, stderr=sp.STDOUT, start_new_session=True)
        wait_for(lambda: (d/'migrated').exists(), child, 'schema')
        db.grant_runtime()
        record('RUNTIME_EXACT_GRANTS_OK LOCK_READS_OK 3 exclusive 7 shared')
        (d/'granted').write_text(db.uid)
        wait_for(lambda: (d/'ready').exists(), child, 'source and incident creation')
        # Only accept a Java listener in this launcher's own Maven process group.
        pid = int(sp.check_output(['lsof','-nP','-t','-iTCP:18080','-sTCP:LISTEN'],text=True).strip())
        require(os.getpgid(pid) == child.pid, 'unrelated backend')
        listener(pid, 18080)
        db.reconcile(False)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        serving = True
        listener(os.getpid(), 4218)
        token, owned = account('owner', first)
        other, foreign = account('other', second)
        require(owned != foreign, 'independent owners')
        original = verify_resources(token, owned, foreign, False)
        unchanged = verify_resources(other, foreign, owned, False)
        browser(first, owned, False)
        record('INITIAL_ANGULAR_OK')
        record('INITIAL_HTTP_OK 2 owners / 5 references and 3 audit events each / 300 gap / conditional 200')
        print('Simulated Angular http://127.0.0.1:4218/login  API http://127.0.0.1:18080')
        print('sim.owner incident', owned, 'sim.other incident', foreign)
        postman(d, owned, foreign)
        print('Within 15 minutes inspect Angular and INC-17..23. Record results separately.')
        checkpoint('Append the simulated second receipt to sim.owner only', 'RECEIVE_300')
        db.verify()
        (d/'receive').write_text(db.uid)
        wait_for(lambda: (d/'completed').exists(), child, 'second receipt')
        listener(pid, 18080)
        require(verify_resources(token, owned, foreign, True) == original, 'historical incident changed')
        require(verify_resources(other, foreign, owned, False) == unchanged, 'other incident changed')
        db.reconcile(True)
        browser(first, owned, True)
        record('UPDATED_ANGULAR_OK')
        record('SECOND_RECEIPT_OK 1000 received / 0 outstanding / open incident and history preserved')
        print('Refresh owner detail now. Check the unchanged other incident. Window: 15 minutes.')
        checkpoint('Close isolated session', 'FINISH')
        (d/'finish').write_text(db.uid)
        require(child.wait(timeout=90) == 0, 'Maven scenario')
        report = API/'target/surefire-reports/TEST-com.resolveai.scenario.IsolatedScenarioIT.xml'
        suite = ET.parse(report).getroot()
        require([suite.get(k) for k in ('tests','failures','errors','skipped')] == ['1','0','0','0'], 'Surefire')
        db.reconcile(True)
        record('ISOLATED_SCENARIO_IT_OK')
    finally:
        if serving:
            server.shutdown()
        server.server_close()
        try:
            if child and child.poll() is None:
                require(os.getpgid(child.pid) == child.pid, 'isolated Maven process group')
                record("CHILD_STOP_REQUESTED_BY_CLEANUP")
                os.killpg(child.pid, signal.SIGTERM)
                child.wait(timeout=45)
        finally:
            try:
                if child:
                    record('MAVEN_EXIT '+str(child.poll()))
                    if child.returncode != 0:
                        record(diagnostics(d/'maven.log'))
            finally:
                if db.proc and db.proc.poll() is None:
                    db.shutdown()
                    record('DISPOSABLE_SHUTDOWN_OK')
    require(all(free(p) for p in (4218, 18080, 13318)), 'isolated ports')
    record('SCENARIO_718_COMPLETE MANUAL_RESULTS_SEPARATE')


def main(ui_builder=build_ui):
    require(not sp.check_output(['git','status','--porcelain','-uall','--','backend/resolveai-api/src/main',
            'backend/resolveai-api/pom.xml','frontend/angular-app','docs/postman'], cwd=ROOT, env=ENV),
            'source drift')
    require(sys.flags.isolated and sys.flags.optimize == 0, 'use python3 -I')
    os.umask(0o077)
    d = Path(tempfile.mkdtemp(prefix='resolve718-', dir='/private/tmp'))
    print('Private simulation directory', d)
    log = d/'checks.txt'

    def record(message):
        print(message, flush=True)
        with log.open('a') as file:
            file.write(message+'\n')

    try:
        execute(d, record, ui_builder)
    except (Exception, KeyboardInterrupt) as error:
        label = str(error) if type(error) is RuntimeError else type(error).__name__
        record('STOP '+label)
        raise SystemExit(1) from None
    finally:
        if log.exists():
            manifest = d/'checks.sha256'
            manifest.write_text(sha(log)+'  checks.txt\n')
            sp.run(['shasum', '-a', '256', '-c', manifest.name], cwd=d, check=True)
            print('Sanitized manifest SHA-256', sha(manifest))


if __name__ == '__main__':
    main()
