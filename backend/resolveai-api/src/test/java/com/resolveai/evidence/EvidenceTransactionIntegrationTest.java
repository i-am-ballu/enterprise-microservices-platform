package com.resolveai.evidence;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
class EvidenceTransactionIntegrationTest {
    @Autowired PlatformTransactionManager manager;
    @Autowired EvidenceReferenceRepository refs;
    @Autowired JdbcTemplate jdbc;

    @Test
    void mandatory() {
        assertThatThrownBy(() -> refs.append(null)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void readOnly() {
        var tx = new TransactionTemplate(manager);
        tx.setReadOnly(true);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> refs.append(null)))
                .hasMessageContaining("writable transaction");
    }

    @Test
    void ownerAbortsAfterFlush() {
        var fixture = fixture();
        var abort = new IllegalStateException("abort");
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            fixture.prepareParents();
            Long id = refs.append(fixture.observation(fixture.incident));
            assertThat(fixture.count("SELECT COUNT(*) FROM evidence_reference WHERE evidence_reference_id=?", id)).isOne();
            throw abort;
        })).isSameAs(abort);
        fixture.verifyRollback();
    }

    @Test
    void storageFailurePoisonsOwnerTransaction() {
        var fixture = fixture();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            try {
                fixture.prepareParents();
                assertThat(fixture.count("SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id=?",
                        Long.MAX_VALUE)).isZero();
                EvidenceTestSupport.rejects(1452, "fk_evidence_reference_incident",
                        () -> refs.append(fixture.observation(Long.MAX_VALUE)));
                assertThat(status.isRollbackOnly()).isTrue();
            } finally {
                status.setRollbackOnly();
            }
        });
        fixture.verifyRollback();
    }

    @jakarta.persistence.PersistenceContext
    jakarta.persistence.EntityManager em;

    private EvidenceTestSupport fixture() {
        var fixture = new EvidenceTestSupport() {};
        fixture.em = em;
        fixture.jdbc = jdbc;
        return fixture;
    }
}
