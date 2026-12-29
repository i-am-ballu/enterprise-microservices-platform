package com.resolveai.audit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AuditIntegrityIntegrationTest extends AuditTestSupport {
    private void insert(Long parent, String actor, Long actorId, String outcome) {
        jdbc.update("""
                INSERT INTO audit_event (business_case_id,actor_type,actor_user_id,action_type,
                    entity_type,entity_id,outcome,correlation_id)
                VALUES (?,?,?,'BUSINESS_CASE_CREATED','BUSINESS_CASE',?,?,?)
                """, parent, actor, actorId, caseId, outcome, code);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void validNullableCombinations(boolean withCase, boolean human) {
        insert(withCase ? caseId : null, human ? "USER" : "SYSTEM", human ? user : null, "SUCCESS");
        var event = events.byCorrelation(correlation, 0, 1).getFirst();
        assertThat(event.getBusinessCaseId()).isEqualTo(withCase ? caseId : null);
        assertThat(event.getActorUserId()).isEqualTo(human ? user : null);
    }

    @ParameterizedTest
    @CsvSource({"0,true","0,false","1000000000,true","1000000000,false",
            "9223372036854775807,true","9223372036854775807,false"})
    void invalidCase(long id, boolean human) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE business_case_id=?",
                Integer.class, id)).isZero();
        rejects(id == 0 ? 3819 : 1452, id == 0 ? "chk_audit_event_case_positive" : "fk_audit_event_case",
                () -> insert(id, human ? "USER" : "SYSTEM", human ? user : null, "SUCCESS"));
    }

    @ParameterizedTest
    @CsvSource({"0,true","0,false","1000000000,true","1000000000,false",
            "9223372036854775807,true","9223372036854775807,false"})
    void invalidActor(long id, boolean withCase) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE user_id=?", Integer.class, id)).isZero();
        rejects(id == 0 ? 3819 : 1452, id == 0 ? "chk_audit_event_actor_positive" : "fk_audit_event_actor",
                () -> insert(withCase ? caseId : null, "USER", id, "SUCCESS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "SYSTEM"})
    void inconsistentActor(String actor) {
        rejects(3819, "chk_audit_event_actor_consistency",
                () -> insert(null, actor, actor.equals("USER") ? null : user, "SUCCESS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "AI"})
    void invalidActorCode(String actor) {
        rejects(3819, "chk_audit_event_actor_type", () -> insert(caseId, actor, user, "SUCCESS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "UNKNOWN"})
    void invalidOutcome(String outcome) {
        rejects(3819, "chk_audit_event_outcome", () -> insert(caseId, "USER", user, outcome));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUCCESS", "DENIED", "FAILURE"})
    void outcomeStorageOnly(String outcome) {
        insert(caseId, "USER", user, outcome);
        assertThat(events.byCorrelation(correlation, 0, 1).getFirst().getOutcome().name()).isEqualTo(outcome);
    }

    @ParameterizedTest
    @CsvSource({"action_type,action", "entity_type,entity_type", "entity_id,entity_positive",
            "correlation_id,correlation", "source_reference,source", "details,details"})
    void invalidColumn(String column, String constraint) {
        // Only the fixed column names in the test cases are substituted.
        insert(caseId, "USER", user, "SUCCESS");
        rejects(3819, "chk_audit_event_" + constraint, () -> jdbc.update(
                "UPDATE audit_event SET " + column + "=? WHERE correlation_id=?",
                column.equals("entity_id") ? "0" : " ", code));
    }

    @Test
    void preventsCaseKeyChange() {
        insert(caseId, "SYSTEM", null, "SUCCESS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE business_case_id=?",
                Integer.class, caseId + 1)).isZero();
        rejects(1451, "fk_audit_event_case", () -> jdbc.update(
                "UPDATE business_case SET business_case_id=? WHERE business_case_id=?", caseId + 1, caseId));
    }

    @Test
    void preventsActorKeyChangeWithoutUnrelatedCaseDependency() {
        String name = "actor-" + code;
        jdbc.update("""
                INSERT INTO app_user (username,password_hash,display_name,active)
                VALUES (?,?,'Actor only',1)
                """, name, java.util.UUID.randomUUID().toString());
        Long actor = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?", Long.class, name);
        insert(null, "USER", actor, "SUCCESS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE user_id=?",
                Integer.class, actor + 1)).isZero();
        rejects(1451, "fk_audit_event_actor", () -> jdbc.update(
                "UPDATE app_user SET user_id=? WHERE user_id=?", actor + 1, actor));
    }

    @Test
    void exactIndexesAndRestrictiveRelationships() {
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(index_name,':',GROUP_CONCAT(column_name ORDER BY seq_in_index))
                FROM information_schema.statistics WHERE table_schema=DATABASE()
                AND table_name='audit_event' AND non_unique=1 GROUP BY index_name
                """, String.class)).containsExactlyInAnyOrder(
                "idx_audit_event_case_time:business_case_id,occurred_at,audit_event_id",
                "idx_audit_event_actor_time:actor_user_id,occurred_at,audit_event_id",
                "idx_audit_event_entity_time:entity_type,entity_id,occurred_at,audit_event_id",
                "idx_audit_event_correlation:correlation_id,occurred_at,audit_event_id");
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(k.constraint_name,':',k.column_name,'->',k.referenced_table_name,'.',k.referenced_column_name)
                FROM information_schema.key_column_usage k JOIN information_schema.referential_constraints r
                USING (constraint_schema,table_name,constraint_name)
                WHERE k.table_schema=DATABASE() AND k.table_name='audit_event'
                AND r.update_rule='RESTRICT' AND r.delete_rule='RESTRICT'
                """, String.class)).containsExactlyInAnyOrder("fk_audit_event_actor:actor_user_id->app_user.user_id",
                "fk_audit_event_case:business_case_id->business_case.business_case_id");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema=DATABASE()
                AND table_name='audit_event' AND constraint_type='CHECK' AND enforced='YES'
                """, Integer.class)).isEqualTo(11);
    }
}
