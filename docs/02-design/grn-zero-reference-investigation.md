# Phase 7.4 GRN zero-reference investigation

## Confirmed V6 behavior

The local diagnostic ran on MySQL 26.7.0 in `resolveai_test_db`. Session and global `foreign_key_checks` were 1, `innodb_native_foreign_keys` was OFF and transaction autocommit was 0. Spring JDBC passed a Java Long zero to the selected parameter. The server echoed zero unchanged. Both direct inserts succeeded and the diagnostic read the following values before rollback.

| Generated grn_id | supersedes_grn_id | duplicate_of_grn_id | Matching composite parent |
|---:|---:|---:|---|
| 152 | 0 | NULL | None |
| 154 | NULL | 0 | None |

The stored rows had orphan references. Neither referenced its generated ID. Both intentional diagnostic failures rolled back successfully. The internal MySQL mechanism remains unconfirmed. The observed settings do not establish causation. Do not change SQL modes or foreign-key settings to reproduce or mitigate this behavior.

## Protection and limits

`GoodsReceiptNote` rejects null IDs on supplied targets, nonpositive IDs, direct self-links and same-document identity links. Absent relationships are allowed. V7 adds two enforced checks in one ALTER. Each link must be NULL or greater than zero. The existing V6 definition already checks these ordinary nullable link columns for mutual exclusion and leaves the self-referencing foreign keys on their restrictive defaults. V7 uses deterministic local expressions and never references the auto-increment column. See the [MySQL CHECK rules](https://dev.mysql.com/doc/refman/26.7/en/create-table-check-constraints.html) and [ALTER TABLE validation rules](https://dev.mysql.com/doc/refman/26.7/en/alter-table.html).

The V6 foreign keys remain necessary for positive parent existence and supplier/order consistency. The unique successor key still limits branching. Neither positivity nor the foreign keys prove that a positive link is non-self, canonical or cycle-free. Authorized Procurement services must verify complete chains, chronology, canonical status, simulation context and effective decisions under concurrency protection. Audit those decisions atomically with the evidence.

## Isolated preflight and verification

Use the existing four test environment variables. Before any Spring test startup, run the read-only preflight below from `backend/resolveai-api`. Enter the isolated runtime password at the MySQL prompt. The subshell stops on query failure or a nonzero count. If incompatible records exist, halt deployment and request evidence review. Do not rewrite or delete historical rows. The enforced ALTER also validates existing rows at execution time.

```sh
(
  set -e
  count=$(mysql --protocol=TCP -h 127.0.0.1 -P 3306 -u resolveai_test_app -p -N -B resolveai_test_db \
    -e 'SELECT COUNT(*) FROM goods_receipt_note WHERE supersedes_grn_id = 0 OR duplicate_of_grn_id = 0')
  [ "$count" = 0 ] || { echo "Stop for GRN evidence review. Count = $count"; exit 1; }
  ./mvnw -o '-Dtest=GoodsReceiptNoteRepositoryIntegrationTest#requiresBothPositiveReferenceChecksToBeEnforced' test
)
```

After successful preflight and migration, inspect the two checks using the same isolated connection.

```sql
SELECT t.constraint_name, t.enforced, c.check_clause
FROM information_schema.table_constraints t
JOIN information_schema.check_constraints c
  ON c.constraint_schema = t.constraint_schema AND c.constraint_name = t.constraint_name
WHERE t.table_schema = 'resolveai_test_db' AND t.table_name = 'goods_receipt_note'
  AND t.constraint_type = 'CHECK'
  AND t.constraint_name IN ('chk_grn_supersedes_positive','chk_grn_duplicate_positive');
```

Require two rows with ENFORCED = YES and the matching nullable positive predicates. Then run the rollback-only diagnostic, both timezone suites and the complete regression.

```sh
./mvnw -o -Dtest=GrnZeroReferenceDiagnosticIT test
./mvnw -o -Duser.timezone=Asia/Kolkata -Dtest=GoodsReceiptNoteRepositoryIntegrationTest,GoodsReceiptLineRepositoryIntegrationTest test
./mvnw -o -Duser.timezone=UTC -Dtest=GoodsReceiptNoteRepositoryIntegrationTest,GoodsReceiptLineRepositoryIntegrationTest test
./mvnw -o clean test
```

For each invalid insert, only MySQL 3819 naming the corresponding V7 check or 1452 naming the corresponding V6 foreign key is healthy. A successful insert still triggers inspection before rollback and fails the diagnostic. Confirm both rollback messages. The opt-in diagnostic is separate from the standard regression inventory.
