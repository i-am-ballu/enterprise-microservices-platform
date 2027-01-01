package com.resolveai.scenario;

import com.resolveai.ResolveAiApplication;
import com.resolveai.TestJwtKey;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.*;
import java.sql.DriverManager;
import java.time.*;
import java.util.UUID;

import static com.resolveai.incident.detection.DeliveryIncidentCreator.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class IsolatedScenarioIT {
    static final String URL = "jdbc:mysql://127.0.0.1:13318/resolveai718?connectionTimeZone=UTC";
    private Path control;

    static void guard(String consent, String url, String runtime, String uuid, String identity) {
        if (!"SIMULATE_718".equals(consent) || !URL.equals(url) || !"scenario_app".equals(runtime)
                || !UUID.fromString(uuid).toString().equals(uuid)
                || !identity.equals(uuid + "|13318|resolveai718|scenario_migrate@127.0.0.1|1|0")) {
            throw new IllegalStateException("Unsafe simulation target");
        }
    }

    private void await(String name) throws Exception {
        long end = System.nanoTime() + Duration.ofMinutes(20).toNanos();
        while (!Files.isRegularFile(control.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
            if (System.nanoTime() >= end) throw new IllegalStateException("Simulation window expired");
            Thread.sleep(250);
        }
        assertEquals(System.getenv("SIM_UUID"), Files.readString(control.resolve(name)));
    }

    @Test
    void isolatedLifecycle() throws Exception {
        var env = System.getenv();
        String uuid = env.get("SIM_UUID");
        assertEquals("SIMULATE_718", env.get("SIM_AUTH"));
        assertEquals(URL, env.get("DB_URL"));
        assertEquals("scenario_app", env.get("DB_USERNAME"));
        control = Path.of(env.get("SIM_DIR"));
        assertEquals(control, control.toRealPath());
        assertTrue(control.toString().matches("/private/tmp/resolve718-[A-Za-z0-9_-]+"));
        assertTrue(Files.readString(control.resolve("data/auto.cnf")).contains("server-uuid=" + uuid));
        Files.createFile(control.resolve("attempted"));
        String migration = env.get("SIM_MIGRATION");
        try (var c = DriverManager.getConnection(URL, "scenario_migrate", migration);
             var st = c.createStatement();
             var rs = st.executeQuery("""
                 SELECT CONCAT_WS('|',@@server_uuid,@@port,DATABASE(),CURRENT_USER(),@@foreign_key_checks,
                  (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE())),@@datadir
                 """)) {
            assertTrue(rs.next());
            guard(env.get("SIM_AUTH"), URL, env.get("DB_USERNAME"), uuid, rs.getString(1));
            assertEquals(control.resolve("data"), Path.of(rs.getString(2)).toRealPath());
        }
        var flyway = Flyway.configure().dataSource(URL, "scenario_migrate", migration)
                .cleanDisabled(true).target("14").load();
        assertEquals(14, flyway.migrate().migrationsExecuted);
        flyway.validate();
        assertEquals(0, flyway.info().pending().length);
        Files.createFile(control.resolve("migrated"));
        await("granted");
        var boot = new SpringApplication(ResolveAiApplication.class);
        boot.addInitializers(new TestJwtKey());
        try (var app = boot.run("--spring.config.location=classpath:/application.properties",
                "--spring.datasource.url=" + URL, "--spring.datasource.username=scenario_app",
                "--spring.flyway.enabled=false", "--spring.jpa.hibernate.ddl-auto=validate",
                "--spring.sql.init.mode=never", "--server.address=127.0.0.1", "--server.port=18080",
                "--resolveai.security.cors.origins=http://127.0.0.1:4218")) {
            var db = app.getBean(JdbcTemplate.class);
            assertEquals(uuid + "|scenario_app@127.0.0.1|resolveai718|13318", db.queryForObject(
                    "SELECT CONCAT_WS('|',@@server_uuid,CURRENT_USER(),DATABASE(),@@port)", String.class));
            var demo = new SimulatedDelivery(app);
            String first = env.get("SIM_FIRST"), second = env.get("SIM_SECOND");
            assertNotEquals(first, second);
            var primary = demo.seed("owner", first);
            var foreign = demo.seed("other", second);
            Thread.sleep(50);
            var measured = db.queryForObject("SELECT UTC_TIMESTAMP(3)", java.time.LocalDateTime.class);
            for (var scope : java.util.List.of(primary, foreign)) {
                demo.observeStock(scope, measured.atOffset(ZoneOffset.UTC));
                var password = scope == primary ? first : second;
                var created = demo.command(scope, password, CREATED);
                var replay = demo.command(scope, password, ALREADY_OPEN);
                assertEquals(created.incidentId(), replay.incidentId());
                assertEquals(created.businessCaseId(), replay.businessCaseId());
            }
            Files.createFile(control.resolve("ready"));
            await("receive");
            demo.complete(primary);
            demo.command(primary, first, NO_SUPPORTED_DISCREPANCY);
            Files.createFile(control.resolve("completed"));
            await("finish");
        }
    }
}
