# Local demo account bootstrap

Phase 4 creates three simulated competition accounts on the local development MySQL instance. It provides no production administration, login, credential reset or complete audit subsystem. The only command result is a count of created and skipped accounts. Keep an operator record of the date, environment and counts without credentials.

| Username | Display name | Sole role | Password environment variable |
| --- | --- | --- | --- |
| demo.procurement | Procurement Executive | PROCUREMENT_EXECUTIVE | DEMO_PROCUREMENT_PASSWORD |
| demo.warehouse | Warehouse Manager | WAREHOUSE_MANAGER | DEMO_WAREHOUSE_PASSWORD |
| demo.finance | Finance Executive | AUTHORIZED_FINANCE_USER | DEMO_FINANCE_PASSWORD |

The command creates active users with one bootstrap assignment each. V1 permits a null assigning user for this operation. No invoice review permissions or scoped approval assignments are created.

## Safety and prerequisites

- V1 and V2 must already be applied. The command disables Flyway, leaves Hibernate on validation and requires all three seeded roles.
- Use a trusted local server on 127.0.0.1 port 3306 and the existing least-privileged development runtime account. It needs read access to all IAM tables and insert access to app_user and user_role. Do not supply migration credentials.
- The only allowed runtime username is `resolveai_app`. Supply `DEMO_EXPECTED_DB_USERNAME` independently when prompted. Both it and the effective datasource username must equal `resolveai_app` exactly. MySQL `CURRENT_USER()` must return `resolveai_app@127.0.0.1` and `USER()` must identify the same login username. Accounts authenticated through `@localhost` or `@%` are rejected, as are `root`, `resolveai_migrator`, test accounts and all other usernames.
- The runner requires demo-provision as the sole active profile, the explicit enabled flag and a non-web application. The profile disables JDBC bind and extraction logging. Do not enable debug tracing or log environment variables.
- Use three distinct passwords from a password manager, each 8–20 Unicode code points inclusive and at most 72 UTF-8 bytes. Demo and production use the [same creation policy](system-architecture.md#phase-2-password-security). Input is preserved, including spaces. The command uses BCrypt cost 12. It checks all three inputs against the creation policy even on repeat runs. Older hashes remain verifiable through PasswordService.matches, but an out-of-range bootstrap input will stop a repeat run without changing accounts.
- The guard checks configuration before database bean creation and checks the live connection inside the transaction. The service checks every password, role and existing account before any inserts. A match requires the exact username spelling, display name, active status, sole expected role and a matching stored hash. Existing records are never changed.
- A mismatch, missing role or uniqueness conflict aborts the transaction. Investigate inconsistencies before retrying. No destructive cleanup is required. If the outcome of a commit is ambiguous, verify the rows before rerunning with the same inputs.

## Isolated tests first

From backend/resolveai-api, use the existing four TEST_* credentials with the dedicated test database. Keep the three demo usernames unused in the test schema. Integration tests import only the service, use generated credentials and roll back. They never activate the development runner.

```sh
./mvnw -o -Dtest=DemoUserProvisioningServiceIntegrationTest test
./mvnw -o test
```

## One-time local command

Run from backend/resolveai-api in Zsh with DB_USERNAME and DB_PASSWORD already exported for development. The subshell keeps the prompted values out of the parent environment. Build before supplying demo secrets. Use the same passwords for a repeat run.

```zsh
./mvnw -DskipTests package && (
  set -e
  set +x
  export DB_URL='jdbc:mysql://127.0.0.1:3306/resolveai_db?connectionTimeZone=UTC'
  unset FLYWAY_PASSWORD
  read -r 'DEMO_EXPECTED_DB_USERNAME?Verified development runtime username: '
  read -rs 'DEMO_PROCUREMENT_PASSWORD?Procurement password: '; echo
  read -rs 'DEMO_WAREHOUSE_PASSWORD?Warehouse password: '; echo
  read -rs 'DEMO_FINANCE_PASSWORD?Finance password: '; echo
  export DEMO_EXPECTED_DB_USERNAME DEMO_PROCUREMENT_PASSWORD DEMO_WAREHOUSE_PASSWORD DEMO_FINANCE_PASSWORD
  java -jar target/resolveai-api-0.0.1-SNAPSHOT.jar \
    --spring.profiles.active=demo-provision \
    --spring.main.web-application-type=none \
    --resolveai.demo.provisioning.enabled=true
)
```

A fresh run should report three created and zero skipped. A matching repeat should report zero created and three skipped. Check for the summary even if the command exits successfully because an inactive runner does no work.

## Diagnosing a failed run

Record only the fixed code following `Demo provisioning failed`. Do not share raw exceptions, SQL traces, environment dumps, passwords or stored hashes. The command reports the first failed check. Check the existing rows before retrying, especially after a transaction failure.

| Code | Check |
| --- | --- |
| `PROFILE_MISMATCH`, `UNSAFE_CONFIGURATION` | Use the sole provisioning profile and the documented launch options. Remove conflicting datasource, pool, JPA or initialization overrides. |
| `DATASOURCE_URL_MISMATCH`, `JDBC_URL_MISMATCH` | The effective configuration or the live JDBC metadata URL respectively must match the exact URL above, including the UTC parameter. |
| `INVALID_RUNTIME_ACCOUNT` | Confirm both independent username inputs are exactly `resolveai_app` and distinct from the migration username. |
| `DATABASE_IDENTITY_MISMATCH`, `DATABASE_PORT_MISMATCH` | Verify the selected schema and server port. A missing identity row also fails the schema check. |
| `AUTHENTICATED_ACCOUNT_MISMATCH`, `LOGIN_USERNAME_MISMATCH` | Check the full MySQL authenticated account and the login username separately. The login host can differ from the authenticated account host. |
| `DATABASE_IDENTITY_CHECK_FAILED` | Connection acquisition inside the session, metadata access or the identity query failed. |
| `MISSING_DEMO_PASSWORD`, `INVALID_PASSWORD_POLICY`, `DUPLICATE_DEMO_PASSWORD` | Re-enter all three distinct secrets in the same subshell. Check the policy above without printing them. |
| `MISSING_BUSINESS_ROLE`, `ACCOUNT_CONSISTENCY_MISMATCH` | Check the V2 catalog and existing account status, spelling, display name and sole role. An incorrect supplied password or unsupported stored value also fails consistency. Do not overwrite existing records. |
| `PASSWORD_ENCODING_FAILED` | Review the local password encoder setup. |
| `DATABASE_PERMISSION_DENIED`, `DATABASE_CONSTRAINT_VIOLATION` | Review runtime privileges or conflicting rows. Do not substitute a privileged login. |
| `PROVISIONING_OPERATION_FAILED`, `TRANSACTION_FAILED` | An unclassified service operation or transaction boundary failed. Verify persisted state before any retry. |

## Read-only verification

Use the development runtime account. Confirm the database name, three rows matching the table above, active flags of 1 and null assigners. A missing assignment shows a null role, and extra assignments produce additional rows. The query does not retrieve hashes.

```sh
mysql --protocol=TCP -h 127.0.0.1 -P 3306 -u "$DB_USERNAME" -p resolveai_db <<'SQL'
SELECT DATABASE(), CURRENT_USER(), USER(), @@port;
SELECT u.username, u.display_name, u.active, r.role_code, ur.assigned_by_user_id
FROM app_user u
LEFT JOIN user_role ur ON ur.user_id = u.user_id
LEFT JOIN `role` r ON r.role_id = ur.role_id
WHERE u.username IN ('demo.procurement', 'demo.warehouse', 'demo.finance')
ORDER BY u.username, r.role_code;
SQL
```
