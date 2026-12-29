package com.resolveai.audit;

import com.resolveai.procurement.entity.Supplier;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Explicitly opt-in. A fresh dedicated server is required, never either application database. */
@SpringJUnitConfig(DisposableAuditCommitIT.Config.class)
class DisposableAuditCommitIT {
    private static final String SCHEMA = "resolveai_v12_rehearsal";
    private static final String USER = "resolveai_v12_probe";
    private static final String URL = "jdbc:mysql://127.0.0.1:13307/" + SCHEMA
            + "?connectionTimeZone=%2B00:00&forceConnectionTimeZoneToSession=true&connectTimeout=5000";

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @Import({AuditEventRepository.class, AuditRecordingService.class})
    static class Config {
        @Bean
        DataSource dataSource() {
            String password = System.getenv("V12_PROBE_PASSWORD");
            String uuid = System.getenv("V12_DISPOSABLE_SERVER_UUID");
            if (!"YES".equals(System.getenv("V12_DISPOSABLE_AUTHORIZED"))
                    || password == null || password.isBlank() || uuid == null || uuid.isBlank()) {
                throw new IllegalStateException("Fresh authorized V12 rehearsal required");
            }
            var source = new AbstractDataSource() {
                @Override
                public Connection getConnection() throws SQLException {
                    var c = DriverManager.getConnection(URL, USER, password);
                    try (var statement = c.prepareStatement("""
                            SELECT DATABASE()='resolveai_v12_rehearsal'
                              AND CURRENT_USER()='resolveai_v12_probe@127.0.0.1'
                              AND @@port=13307 AND @@server_uuid=? AND VERSION() LIKE '26.7.0%'
                              AND @@global.foreign_key_checks=1 AND @@session.foreign_key_checks=1
                              AND @@global.innodb_native_foreign_keys=0 AND @@session.time_zone='+00:00'
                            """)) {
                        statement.setString(1, uuid);
                        try (var row = statement.executeQuery()) {
                            if (!row.next() || !row.getBoolean(1)) {
                                throw new SQLException("Disposable identity mismatch");
                            }
                        }
                        return c;
                    } catch (SQLException failure) {
                        c.close();
                        throw failure;
                    }
                }

                @Override
                public Connection getConnection(String user, String secret) throws SQLException {
                    throw new SQLException("Credential overrides forbidden");
                }
            };
            assertThat(new JdbcTemplate(source).queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class))
                    .isZero();
            Flyway.configure().dataSource(source).defaultSchema(SCHEMA).schemas(SCHEMA).createSchemas(false)
                    .cleanDisabled(true).baselineOnMigrate(false).target("12").load().migrate();
            return source;
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setPackagesToScan("com.resolveai.audit", "com.resolveai.procurement.entity");
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.jdbc.time_zone", "UTC"));
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
    }

    @Autowired AuditRecorder recorder;
    @Autowired DataSource source;
    @Autowired JpaTransactionManager manager;
    @PersistenceContext EntityManager em;

    private long insertBusinessAndAudit(JdbcTemplate jdbc, UUID correlation) {
        // Distinct creator and actor isolate the actor FK from fk_business_case_creator.
        for (String name : new String[]{"creator", "actor"}) {
            jdbc.update("INSERT INTO app_user(username,password_hash,display_name,active) VALUES (?,?,?,0)",
                    name, UUID.randomUUID().toString(), name);
        }
        jdbc.update("""
                INSERT INTO business_case(case_number,title,created_by_user_id,status)
                SELECT 'FIXTURE','Commit proof',user_id,'OPEN' FROM app_user WHERE username='creator'
                """);
        Long id = jdbc.queryForObject("SELECT business_case_id FROM business_case", Long.class);
        Long actor = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='actor'", Long.class);
        return recorder.recordMandatory(new AuditEventCommand(id, AuditActorType.USER, actor,
                AuditAction.BUSINESS_CASE_CREATED, id, correlation, null, null));
    }

    @Test
    void lateFlushRollsBackThenSuccessfulCommitProtectsBothParents() {
        var jdbc = new JdbcTemplate(source);
        var tx = new TransactionTemplate(manager);
        var correlation = AuditEventCommand.newCorrelationId();
        AuditTestSupport.rejects(3819, "chk_supplier_name", () -> tx.executeWithoutResult(status -> {
            var supplier = new Supplier("ATOMIC", "Fixture", true, true);
            em.persist(supplier);
            assertThat(insertBusinessAndAudit(jdbc, correlation)).isPositive();
            // Force a dirty UPDATE only on JPA commit, after the successful audit flush.
            ReflectionTestUtils.setField(supplier, "name", " ");
        }));
        for (String table : new String[]{"supplier", "app_user", "business_case", "audit_event"}) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).isZero();
        }

        Long saved = tx.execute(status -> insertBusinessAndAudit(jdbc, correlation));
        // Unpooled datasource, outside the transaction. This read uses a new physical connection.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_event a JOIN business_case b USING (business_case_id)
                JOIN app_user u ON u.user_id=a.actor_user_id
                WHERE a.entity_id=b.business_case_id AND b.case_number='FIXTURE' AND u.username='actor'
                  AND a.audit_event_id=? AND a.correlation_id=? AND a.outcome='SUCCESS'
                """, Integer.class, saved, correlation.toString())).isOne();
        AuditTestSupport.rejects(1451, "fk_audit_event_actor",
                () -> jdbc.update("DELETE FROM app_user WHERE username='actor'"));
        AuditTestSupport.rejects(1451, "fk_audit_event_case",
                () -> jdbc.update("DELETE FROM business_case WHERE case_number='FIXTURE'"));
    }
}
