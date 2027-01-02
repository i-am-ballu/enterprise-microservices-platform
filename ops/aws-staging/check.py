"""Read-only source and browser artifact checks for the approved V15 baseline."""
from pathlib import Path
import re
import subprocess
import sys

ops = Path(__file__).resolve().parent
repo = ops.parents[1]
baseline = '508de251e21d3ba786bf1243907c86bf38e5ae09'
migration = repo / 'backend/resolveai-api/src/main/resources/db/migration'
files = sorted(migration.glob('*.sql'))
if len(files) != 15:
    sys.exit('Unexpected migration inventory')
for path in files:
    original = subprocess.check_output(['git', 'show', baseline + ':' + str(path.relative_to(repo))], cwd=repo)
    if original != path.read_bytes():
        sys.exit('Historical migration changed: ' + path.name)

sql = re.sub(r'--[^\n]*', '', '\n'.join(f.read_text() for f in files)).lower().replace("`", "")
tables = re.findall(r'create table (\w+)\s*\((.*?)\)\s*engine', sql, re.S)
keys = set()
for name, body in tables:
    for cols in re.findall(r'(?:primary key|unique key \w+)\s*\(([^)]+)\)', body):
        keys.add((name, ''.join(cols.split())))
    for col in re.findall(r'^\s*(\w+) [^,\n]*primary key', body, re.M):
        keys.add((name, col))
refs = re.findall(r'references (\w+)\s*\(([^)]+)\)', sql)
if (len(tables), len(refs), len(re.findall(r'\bcheck\s*\(', sql))) != (22, 42, 110):
    sys.exit('Unexpected DDL inventory')
for table, fields in refs:
    if (table, ''.join(fields.split())) not in keys:
        sys.exit('Review referenced key on ' + table)
print('V1–V15 byte match, 22 application tables, 42 unique-key references, 110 CHECK declarations')

for name, terms in {
    'resolveai.service': ['LoadCredential=DB_PASSWORD:', 'LoadCredential=JWT_SECRET_BASE64:', 'configtree:%d/'],
    'application-aws-staging.properties': ['server.address=127.0.0.1', 'spring.flyway.enabled=false',
        'spring.sql.init.mode=never', 'spring.jpa.hibernate.ddl-auto=validate', 'sslMode=REQUIRED'],
    'mysql-staging.cnf': ['bind-address=127.0.0.1', 'mysqlx=OFF', 'require_secure_transport=ON'],
    'resolveai-locations.conf': ['proxy_pass http://127.0.0.1:8080;', 'proxy_next_upstream off;', 'location ^~ /actuator { return 404; }'],
}.items():
    text = (ops / name).read_text()
    if not all(term in text for term in terms):
        sys.exit('Missing staging safeguard in ' + name)
print('Staging template controls present (static only)')
if len(sys.argv) != 2:
    sys.exit('Supply the staging browser artifact directory')
assets = Path(sys.argv[1])
for html in ['index.csr.html', 'login/index.html']:
    page = (assets / html).read_text()
    main = re.search(r'src="(main-[\w-]+\.js)"', page)
    if not main or 'Staging initialization failed' not in (assets / main[1]).read_text():
        sys.exit('Missing staging entry in ' + html)
if any(assets.rglob('*.map')) or any(assets.rglob('*.mjs')):
    sys.exit('Unexpected server assets or source maps')
print('Staging shell and prerendered login share staging entry, no maps or server modules')
