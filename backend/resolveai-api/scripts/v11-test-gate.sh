#!/usr/bin/env bash
# Only for the isolated test schema. External writer exclusion must span the entire window.
set -euo pipefail
cd "$(dirname "$0")/.."
case "${1:-}" in
  preflight|apply) version=10 ;;
  verify) version=11 ;;
  *) echo "Usage: bash scripts/v11-test-gate.sh preflight|apply|verify" >&2; exit 2 ;;
esac
if [[ "$1" == apply ]]; then
  [[ ${V11_REHEARSAL_PASSED:-} == YES && ${V11_WRITERS_STOPPED:-} == YES ]] ||
    { echo "Require successful disposable rehearsal and exclusive maintenance window" >&2; exit 1; }
  [[ ${TEST_DB_USERNAME:-} == resolveai_test_app && ${TEST_FLYWAY_USERNAME:-} == resolveai_test_migrator ]] ||
    { echo "Expected isolated test accounts" >&2; exit 1; }
  : "${TEST_DB_PASSWORD:?Missing TEST_DB_PASSWORD}" "${TEST_FLYWAY_PASSWORD:?Missing TEST_FLYWAY_PASSWORD}"
fi

# Prompt at the terminal. Never pass a secret in process arguments.
report=$(mysql --no-defaults --protocol=TCP -h 127.0.0.1 -P 3306 -u resolveai_test_migrator -p \
  --batch --raw --skip-column-names resolveai_test_db <<SQL
SELECT DATABASE(), CURRENT_USER(), VERSION(), @@foreign_key_checks, @@global.foreign_key_checks,
       @@global.innodb_native_foreign_keys;
SELECT installed_rank, version, script, checksum, success FROM flyway_schema_history ORDER BY installed_rank;
SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY table_name;
SHOW CREATE TABLE business_case;
SHOW CREATE TABLE delivery_incident;
SELECT table_name,index_name,non_unique,GROUP_CONCAT(column_name ORDER BY seq_in_index)
FROM information_schema.statistics WHERE table_schema=DATABASE()
AND table_name IN ('business_case','delivery_incident')
GROUP BY table_name,index_name,non_unique ORDER BY table_name,index_name;
SELECT k.table_name,k.constraint_name,k.ordinal_position,k.column_name,k.referenced_table_name,
       k.referenced_column_name,r.update_rule,r.delete_rule
FROM information_schema.key_column_usage k JOIN information_schema.referential_constraints r
 USING (constraint_schema,table_name,constraint_name)
WHERE k.table_schema=DATABASE() AND k.table_name IN ('business_case','delivery_incident')
ORDER BY k.constraint_name,k.ordinal_position;
SELECT table_name,constraint_name,enforced FROM information_schema.table_constraints
WHERE table_schema=DATABASE() AND table_name IN ('business_case','delivery_incident')
AND constraint_type='CHECK';
SELECT 'missing_order', COUNT(*) FROM delivery_incident i LEFT JOIN purchase_order p
  ON p.purchase_order_id=i.purchase_order_id WHERE p.purchase_order_id IS NULL
UNION ALL SELECT 'invalid_line', COUNT(*) FROM delivery_incident i LEFT JOIN purchase_order_line l
  ON l.po_line_id=i.po_line_id AND l.purchase_order_id=i.purchase_order_id
  WHERE i.po_line_id IS NOT NULL AND l.po_line_id IS NULL
UNION ALL SELECT 'missing_case', COUNT(*) FROM delivery_incident i LEFT JOIN business_case b
  ON b.business_case_id=i.business_case_id WHERE b.business_case_id IS NULL
UNION ALL SELECT 'nonpositive', COUNT(*) FROM delivery_incident
  WHERE business_case_id<=0 OR purchase_order_id<=0 OR po_line_id<=0
UNION ALL SELECT 'invalid_creator', COUNT(*) FROM business_case b LEFT JOIN app_user u
  ON u.user_id=b.created_by_user_id WHERE b.created_by_user_id<=0 OR u.user_id IS NULL;
SELECT 'fixture_counts',
 (SELECT COUNT(*) FROM business_case),(SELECT COUNT(*) FROM delivery_incident),
 (SELECT COUNT(*) FROM app_user),(SELECT COUNT(*) FROM user_role),
 (SELECT COUNT(*) FROM supplier),(SELECT COUNT(*) FROM product),
 (SELECT COUNT(*) FROM purchase_order),(SELECT COUNT(*) FROM purchase_order_line),
 (SELECT COUNT(*) FROM supplier_confirmation),(SELECT COUNT(*) FROM goods_receipt_note),
 (SELECT COUNT(*) FROM goods_receipt_line),(SELECT COUNT(*) FROM procurement_invoice),
 (SELECT COUNT(*) FROM procurement_invoice_line),(SELECT COUNT(*) FROM inventory_snapshot),
 (SELECT COUNT(*) FROM production_requirement),(SELECT COUNT(*) FROM \`role\`);
WITH indexes_v AS (
 SELECT index_name, non_unique, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS cols
 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='delivery_incident'
 GROUP BY index_name, non_unique
)
SELECT IF(
 DATABASE()='resolveai_test_db' AND SUBSTRING_INDEX(CURRENT_USER(),'@',1)='resolveai_test_migrator'
 AND @@foreign_key_checks=1 AND @@global.foreign_key_checks=1 AND @@global.innodb_native_foreign_keys=0
 AND (SELECT COUNT(*) FROM flyway_schema_history)=$version
 AND (SELECT COUNT(DISTINCT CAST(version AS UNSIGNED)) FROM flyway_schema_history
      WHERE success=1 AND version REGEXP '^[1-9][0-9]*$' AND CAST(version AS UNSIGNED) BETWEEN 1 AND $version)=$version
 AND (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE')=17
 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE()
      AND table_name IN ('business_case','delivery_incident'))=16
 AND (SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema=DATABASE()
      AND table_name IN ('business_case','delivery_incident') AND constraint_type='CHECK' AND enforced='YES')=12
 AND (SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE()
      AND table_name IN ('business_case','delivery_incident') AND update_rule='RESTRICT' AND delete_rule='RESTRICT')=4
 AND (SELECT COUNT(DISTINCT table_name,index_name) FROM information_schema.statistics WHERE table_schema=DATABASE()
      AND table_name IN ('business_case','delivery_incident') AND non_unique=1)=6
 AND (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE()
      AND table_name='business_case' AND index_name='uq_business_case_number' AND non_unique=0 AND column_name='case_number')=1
 AND EXISTS (SELECT 1 FROM indexes_v WHERE index_name='idx_delivery_incident_line_order'
             AND non_unique=1 AND cols='po_line_id,purchase_order_id')
 AND EXISTS (SELECT 1 FROM indexes_v WHERE non_unique=1
      AND index_name=IF($version=10,'idx_delivery_incident_order_scope','idx_delivery_incident_order')
      AND cols=IF($version=10,'purchase_order_id,po_line_id,incident_type,status','purchase_order_id'))
 AND NOT EXISTS (SELECT 1 FROM indexes_v WHERE
      index_name=IF($version=10,'idx_delivery_incident_order','idx_delivery_incident_order_scope')),
 'SCHEMA_OK','STOP');
SQL
)
printf '%s\n' "$report"
awk '
/^(missing_order|invalid_line|missing_case|nonpositive|invalid_creator)[[:space:]]/ {
  checks++; if ($2 != 0) bad=1
}
$1=="fixture_counts" {
  fixtures++; for (i=2;i<=16;i++) if ($i != 0) bad=1
  if (NF != 17 || $17 != 3) bad=1
}
END {exit !(checks==5 && fixtures==1 && !bad && $0=="SCHEMA_OK")}' <<< "$report" ||
  { echo "STOP: schema, migration history, integrity or clean test baseline mismatch" >&2; exit 1; }

if [[ "$1" == apply ]]; then
  ./mvnw -o -e -Dtest=ResolveAiApplicationTests test
fi
