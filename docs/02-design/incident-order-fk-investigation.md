# Phase 7.7 incident order foreign-key investigation

## Observed failure and scope

The guarded V10 diagnostic on MySQL 26.7.0 in resolveai_test_db verified both foreign keys, session and global foreign_key_checks=1, innodb_native_foreign_keys=OFF and autocommit=0. JDBC echoes matched. Zero failed with 3819 and chk_delivery_incident_order_positive. Each missing positive order (9223372036854775807 and 1000000000) with a null line inserted one incident. Readback showed the submitted order ID and no parent. All probes rolled back. Independent checks found no surviving orphans.

[MySQL Bug #121438](https://bugs.mysql.com/bug.php?id=121438) reports a close match. V10's idx_delivery_incident_order_scope starts with the mandatory purchase_order_id and also indexes nullable po_line_id, incident_type and status. The line is outside the direct FK. Its absence legitimately exempts the optional composite relationship only. The internal cause remains unconfirmed.

Static V1–V10 review found this pattern on the V10 direct order index. V1 has a required role suffix on the user key and a separate optional assigner index. V2 and V3 add no FKs. V4, V5, V6 and V8 use required scope columns or explicitly nullable links within the FK itself. V5 confirmation and V6 GRN links share order context with other constraints. V7 separately protects the proven GRN zero-link issue. V9's wider product and line indexes have required suffixes. A metadata match merits review and targeted DML tests. It does not prove corruption.

## Verified V11 correction

One ALTER replaces the wider index with idx_delivery_incident_order(purchase_order_id). The composite index idx_delivery_incident_line_order(po_line_id, purchase_order_id) and all FK definitions remain. No triggers, server changes or additional indexes. An order-only lookup may scan more candidates for type/status. Compare EXPLAIN for null and exact line scopes with representative volume before considering any further index. Never silently restore a nullable suffix to the direct FK index.

## Verification evidence

On an independent empty MySQL 26.7.0 instance, the harness applied V1–V10, kept a valid historical incident, observed one orphan for order 1000000000 with a null line and rolled it back. Zero orphans remained before applying the actual V11 migration. The original ID, case, order, null scope and OPEN status survived. Independent inspection after 11/11 passes found 11 successful migrations, 17 tables, all four restrictive incident FKs, seven intentional incident fixtures and zero missing orders, missing cases or invalid line relationships.

The isolated test deployment passed the two original regression cases and all three diagnostic inputs. Zero failed with 3819 on `chk_delivery_incident_order_positive`. Both absent positive IDs failed with SQLSTATE 23000, error 1452 on `fk_delivery_incident_order`. Controlled updates also covered clearing the line and changing the order, cross-order rejection and valid scope changes. On the disposable instance, deleting a referenced order or changing its primary key failed with 23000/1451 on the same FK. These parents had no unrelated dependents.

Each cell in the last two columns represents a separate passing race. The observer matched the blocking and waiting connection IDs through Performance Schema before releasing the first transaction.

| First operation | Waiting operation | First commits | First rolls back |
|---|---|---|---|
| Insert incident | Delete order | Delete rejected, 1451 | Delete succeeds |
| Insert incident | Change order PK | Change rejected, 1451 | Change succeeds |
| Delete order | Insert incident | Insert rejected, 1452 | Insert succeeds |
| Change order PK | Insert incident | Insert rejected, 1452 | Insert succeeds |

All eight verified lock waits completed without unexpected deadlocks or timeouts. Each case checked final parent and child state and zero orphans. The [acceptance record](phase-7-7-acceptance.md) separates these cases from repeat runs.

## JDBC authentication investigation

Two gate attempts passed the interactive CLI preflight but failed during Flyway connection initialization with SQLSTATE 28000 and MySQL 1045. Each context run had two errors. The CLI prompts independently. Surefire inherits exported credentials and the test guard compares the Spring-bound migration password with the fork's `TEST_FLYWAY_PASSWORD`. Boot supplies a separate migration datasource. CLI `CURRENT_USER()` showed the numeric loopback account while the denial reported localhost. A failed login does not establish the selected account. A credential mismatch was investigated but its precise cause remains unconfirmed. Subsequent successful deployment established recovery.

From `backend/resolveai-api` in a trusted terminal with the four test credentials already exported, run the following read-only diagnostic. Use the project-resolved driver version.

```sh
JAR="$HOME/.m2/repository/com/mysql/mysql-connector-j/26.10.0/mysql-connector-j-26.10.0.jar"
java -cp "$JAR" scripts/TestJdbcConnectivity.java --compare
```

The Java 21 source launcher uses only Connector/J. The script pins both resource URLs to loopback port 3306 and `resolveai_test_db`, checks the test account names and uses `TEST_FLYWAY_USERNAME`, `TEST_FLYWAY_PASSWORD`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD` separately. Optional `--compare` compares hidden input against each JVM password and skips that connection on mismatch. Its only query reads identity, port and version. Failures expose SQLSTATE and vendor code only. Keep host, account and UUID output private. A successful result checks direct JDBC access only. It does not load Spring overrides, run Flyway or replace the database guard. Stop after failure to avoid repeated login attempts.

## Rehearsal requires separate authorization

Do not start a normal application or database-backed Spring test from this checkout before the approved window. Flyway auto-migrates. The exact V11 migration contains no preflight logic. Application startup and Flyway history locks do not exclude other writers.

Obtain explicit approval for a fresh disposable MySQL 26.7.0 instance reachable only on 127.0.0.1:13306 with a distinct verified server UUID, the same FK mode and enabled checks, UTC sessions and Performance Schema lock instrumentation. No production data, replication or other clients. Have an administrator provision the empty resolveai_v11_rehearsal schema and dedicated resolveai_v11_probe account with SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX and REFERENCES on this disposable schema only, plus SELECT on performance_schema.data_lock_waits and performance_schema.threads. No privileges on existing schemas. Use independently supplied credentials. No existing account needs extra privileges.

From backend/resolveai-api, with V11_PROBE_PASSWORD securely exported, compare the UUID with the administrator's independently supplied value.

```sh
mysql --no-defaults --protocol=TCP -h 127.0.0.1 -P 13306 -u resolveai_v11_probe -p resolveai_v11_rehearsal \
  -e 'SELECT @@server_uuid, DATABASE(), CURRENT_USER(), VERSION(), @@global.innodb_native_foreign_keys, @@foreign_key_checks'
export V11_DISPOSABLE_SERVER_UUID='replace-with-verified-disposable-uuid'
V11_DISPOSABLE_AUTHORIZED=YES ./mvnw -o -e -Dtest=DisposableIncidentOrderIT test
```

This standalone test uses no Spring application datasource. It requires an empty schema, migrates through V10, retains a valid historical fixture, reproduces and rolls back an orphan, checks integrity and runs V11 with the same mode. The comparison deliberately stops if V10 cannot reproduce the failure. The 11 invocations cover positive-ID rejection, isolated parent delete/key changes and eight races. Fresh orders have no PO lines or unrelated dependents. The observer verifies a real lock wait between the two sessions. Tests require the exact 1451 or 1452 and FK name after the winner commits, or successful waiting DML after rollback. Lock timeouts and deadlocks fail. Committed fixtures remain only on the disposable instance. Have its owner retire the instance after evidence collection. Never reuse it for another rehearsal.

## Isolated test database deployment

The following is the historical V10-to-V11 procedure. Both environments have reached V11. On an existing V11 test schema use only the read-only `verify` gate for schema inspection. Never replay preflight or apply against that baseline.

After successful rehearsal and approval, have the operator stop all writers and exclude concurrent access to resolveai_test_db except the verification operator. Keep that exclusion in force from before preflight through postflight. The environment acknowledgments below attest to these external prerequisites. They cannot implement a database-wide write fence. Never point these commands at development.

The gate requires the existing test credentials and prompts for the test migrator's password for read-only inspection. This account needs visibility of the test schema and history. The gate is deliberately restricted to the verified clean test baseline. Inspect the printed SHOW CREATE, FK ordering, history, indexes and counts. Require V1–V10 successful, both existing supporting indexes and zero incompatible rows. Stop on any mismatch or unavailable writer exclusion. Do not modify evidence.

```sh
bash scripts/v11-test-gate.sh preflight
V11_WRITERS_STOPPED=YES V11_REHEARSAL_PASSED=YES bash scripts/v11-test-gate.sh apply
bash scripts/v11-test-gate.sh verify
./mvnw -o '-Dtest=DeliveryIncidentRepositoryIntegrationTest#directOrderKeyAppliesEvenWithoutLine' test
./mvnw -o -Dtest=IncidentOrderReferenceDiagnosticIT test
suite=BusinessCaseRepositoryIntegrationTest,DeliveryIncidentRepositoryIntegrationTest,IncidentEvidenceFoundationIntegrationTest,IncidentOrderIntegrityIntegrationTest
./mvnw -o -Duser.timezone=Asia/Kolkata "-Dtest=$suite" test
./mvnw -o -Duser.timezone=UTC "-Dtest=$suite" test
./mvnw -o -Dtest=ProcurementParentUpdateIntegrationTest test
./mvnw -o clean test
./mvnw -o -Dtest=GrnZeroReferenceDiagnosticIT test
bash scripts/v11-test-gate.sh verify
```

Run one command at a time. Stop immediately on failure. Preserve the original MySQL error and Flyway output, inspect history and live DDL and request review. Do not assume MySQL DDL can be rolled back by Spring. Never disable checks, clean, repair or bypass validation. Keep future development deployments separately authorized.

The verify command prints all tables, columns via SHOW CREATE, migration history, FK components and rules, indexes, checks and orphan counts. Require 17 tables, 11 successful migrations, 16 incident columns, four restrictive FKs, 12 enforced checks, six non-unique secondary indexes and one unique business index. Fixture counts in order are business_case, delivery_incident, app_user, user_role, supplier, product, purchase_order, purchase_order_line, supplier_confirmation, goods_receipt_note, goods_receipt_line, procurement_invoice, procurement_invoice_line, inventory_snapshot, production_requirement and role. Expect fifteen zeros and three roles.
