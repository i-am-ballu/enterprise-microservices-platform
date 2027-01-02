package com.resolveai.scenario;

import com.resolveai.ResolveAiApplication;
import com.resolveai.TestJwtKey;
import com.resolveai.approval.*;
import com.resolveai.audit.*;
import com.resolveai.identity.service.*;
import com.resolveai.incident.detection.*;
import com.resolveai.procurement.assessment.InvoiceReconciliation.Match;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.*;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;

import java.nio.file.*;
import java.sql.DriverManager;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static com.resolveai.approval.ReviewPolicy.*;
import static com.resolveai.approval.ReviewPolicy.Decision.*;
import static com.resolveai.approval.ReviewPolicy.State.*;
import static com.resolveai.audit.AuditAction.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/** One ordered, non-repeatable lifecycle. Only the private launcher may prepare the two fresh schemas. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@org.junit.jupiter.api.parallel.Execution(org.junit.jupiter.api.parallel.ExecutionMode.SAME_THREAD)
class IsolatedInvoiceReviewIT {
    private static final String PREFIX = "jdbc:mysql://127.0.0.1:13320/";
    private static final String URL = PREFIX + "resolve720?connectionTimeZone=UTC";
    private final String uuid = System.getenv("B720_UUID");
    private final String secret = UUID.randomUUID().toString().substring(0,20);
    private Path dir;
    private ConfigurableApplicationContext app, fixtures;
    private SimulatedDelivery demo;
    private SimulatedDelivery.Scope first, second, disputed;
    private long reviewer, incident, id;
    private UserInfo finance, other, owner;
    private InvoiceReviews reviews;
    private InvoiceReferral.Requests requests;
    private JdbcTemplate db, setup;
    private String stale;
    private Gate gate;
    private int completed;

    private void signal(String name, String value) throws Exception {
        Files.writeString(dir.resolve(name), value, StandardOpenOption.CREATE_NEW);
    }

    private void await(String marker, int seconds) throws Exception {
        var file = dir.resolve(marker);
        long end = System.nanoTime() + SECONDS.toNanos(seconds);
        while (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            if (System.nanoTime() >= end) fail("Timed out at " + marker);
            Thread.sleep(25);
        }
        assertEquals(uuid, Files.readString(file));
    }

    private void migrate(String schema, int initial, int target) throws Exception {
        String url = PREFIX + schema + "?connectionTimeZone=UTC";
        var password = System.getenv("B720_MIGRATE");
        try (var c = DriverManager.getConnection(url,"review_migrate",password);
             var st = c.createStatement();
             var rs = st.executeQuery("""
                     SELECT CONCAT_WS('|',@@server_uuid,@@port,DATABASE(),CURRENT_USER(),@@foreign_key_checks,
                     @@innodb_native_foreign_keys,(SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE())),
                     @@datadir
                     """)) {
            assertTrue(rs.next());
            assertEquals(uuid+"|13320|"+schema+"|review_migrate@127.0.0.1|1|0|"+initial,rs.getString(1));
            assertEquals(dir.resolve("data"),Path.of(rs.getString(2)).toRealPath());
        }
        var flyway = Flyway.configure().dataSource(url,"review_migrate",password)
                .cleanDisabled(true).target(String.valueOf(target)).load();
        assertEquals(initial == 0 ? target : 1, flyway.migrate().migrationsExecuted);
        if (target == 15) {
            flyway.validate();
            assertEquals(0,flyway.info().pending().length);
        }
    }

    private ConfigurableApplicationContext boot(boolean fixture) {
        var spring = new SpringApplication(ResolveAiApplication.class);
        if (!fixture) { spring.setAdditionalProfiles("isolated720"); spring.addPrimarySources(java.util.List.of(Controls.class)); }
        spring.addInitializers(new TestJwtKey(), context -> context.getEnvironment().getPropertySources().addFirst(
                new org.springframework.core.env.MapPropertySource("isolated",java.util.Map.of(
                        "DB_PASSWORD",System.getenv(fixture ? "B720_FIXTURE" : "B720_RUNTIME")))));
        String account = fixture ? "review_fixture" : "review_runtime";
        var result = spring.run("--spring.config.location=classpath:/application.properties",
                "--spring.datasource.url="+URL, "--spring.datasource.username="+account,
                "--spring.flyway.enabled=false","--spring.jpa.hibernate.ddl-auto=validate",
                "--spring.sql.init.mode=never","--server.address=127.0.0.1","--server.port=0",
                "--resolveai.approval.enabled="+!fixture,"--resolveai.approval.finance-user-id="+reviewer);
        assertEquals(uuid+"|"+account+"@127.0.0.1|resolve720|13320",result.getBean(JdbcTemplate.class)
                .queryForObject("SELECT CONCAT_WS('|',@@server_uuid,CURRENT_USER(),DATABASE(),@@port)",String.class));
        return result;
    }

    @BeforeAll void provisionedOnly() throws Exception {
        assertEquals("ISOLATED_720",System.getenv("B720_AUTH"));
        assertEquals(UUID.fromString(uuid).toString(),uuid);
        dir = Path.of(System.getenv("B720_DIR"));
        assertTrue(dir.toString().matches("/private/tmp/resolve720-[a-zA-Z0-9_-]+"));
        assertEquals(dir,dir.toRealPath());
        assertTrue(Files.readAllLines(dir.resolve("data/auto.cnf")).contains("server-uuid="+uuid));
        assertEquals("review_runtime", System.getenv("DB_USERNAME"));
        assertEquals(URL, System.getenv("DB_URL"));
        signal("attempted",uuid);
        migrate("fresh720",0,15);
        migrate("resolve720",0,14);
        signal("baseline",uuid);
        await("seed",60);
        try (var seed = boot(true)) {
            var builder = new SimulatedDelivery(seed);
            reviewer = builder.finance("fin.main",secret);
            builder.finance("fin.other",secret);
            first = builder.seed("one",secret);
            second = builder.seed("two",secret);
            disputed = builder.seed("disputed",secret,java.math.BigDecimal.valueOf(1250));
        }
        signal("populated",uuid);
        await("upgrade",90);
        migrate("resolve720",20,15);
        signal("upgraded",uuid);
        await("granted",90);
        fixtures = boot(true);
        setup = fixtures.getBean(JdbcTemplate.class);
        demo = new SimulatedDelivery(fixtures);
        app = boot(false);
        db = app.getBean(JdbcTemplate.class);
        reviews = app.getBean(InvoiceReviews.class);
        requests = app.getBean(InvoiceReferral.Requests.class);
        gate = app.getBean(Gate.class);
        var manager = (AbstractPlatformTransactionManager)app.getBean(PlatformTransactionManager.class);
        manager.addListener(new TransactionExecutionListener() {
            @Override public void afterBegin(TransactionExecution transaction, Throwable failure) {
                if (failure == null && gate.worker.get() != null)
                    gate.worker.get().complete(db.queryForObject("SELECT CONNECTION_ID()",Long.class));
            }
        });
        var credentials = app.getBean(CredentialService.class);
        finance = credentials.authenticate("fin.main",secret);
        other = credentials.authenticate("fin.other",secret);
        owner = credentials.authenticate("sim.one",secret);
        incident = new SimulatedDelivery(app).command(first,secret,DeliveryIncidentCreator.Status.CREATED).incidentId();
    }

    @AfterAll void close() {
        if (app != null) app.close();
        if (fixtures != null) fixtures.close();
    }

    private <T> T as(UserInfo actor, Supplier<T> task) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                actor,null,actor.roles().stream().map(r -> new SimpleGrantedAuthority("ROLE_"+r.name())).toList()));
        try { return task.get(); } finally { SecurityContextHolder.clearContext(); }
    }

    private InvoiceReviews.Detail detail() { return as(finance,() -> reviews.detail(id)); }
    private Command action(Decision decision) { return new Command(decision,"Simulated human review",detail().evidenceVersion()); }
    private InvoiceReviews.Summary decide(Command c) { return as(finance,() -> reviews.decide(id,c)); }
    private int count(String table) { return db.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class); }

    static final class AuditFailure extends RuntimeException {}
    static final class Gate {
        final ThreadLocal<CompletableFuture<Long>> worker = new ThreadLocal<>();
        volatile AuditAction held;
        volatile boolean fail;
        volatile CountDownLatch entered, release;
    }

    @TestConfiguration(proxyBeanMethods=false)
    @Profile("isolated720")
    static class Controls {
        @Bean Gate gate() { return new Gate(); }
        @Bean @Primary AuditRecorder controlled(@Qualifier("auditRecordingService") AuditRecorder real, Gate control) {
            return command -> {
                Long result = real.recordMandatory(command);
                if (control.fail && command.action()==INVOICE_APPROVED) throw new AuditFailure();
                if (command.action()==control.held) {
                    control.entered.countDown();
                    try {
                        if (!control.release.await(15,SECONDS)) throw new IllegalStateException("Observer not released");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }
                return result;
            };
        }
    }

    private Future<InvoiceReviews.Summary> start(ExecutorService pool, CompletableFuture<Long> connection,
                                                  Supplier<InvoiceReviews.Summary> command) {
        return pool.submit(() -> {
            gate.worker.set(connection);
            try { return command.get(); } finally { gate.worker.remove(); }
        });
    }

    private InvoiceReviews.Summary race(String label, AuditAction held, Supplier<InvoiceReviews.Summary> win,
                                        Supplier<InvoiceReviews.Summary> wait) throws Exception {
        gate.entered = new CountDownLatch(1);
        gate.release = new CountDownLatch(1);
        gate.held = held;
        var pool = Executors.newFixedThreadPool(2);
        var a = new CompletableFuture<Long>();
        var b = new CompletableFuture<Long>();
        try {
            var winner = start(pool,a,win);
            assertTrue(gate.entered.await(8,SECONDS));
            var waiter = start(pool,b,wait);
            try {
                signal(label,b.get(3,SECONDS)+" "+a.get(1,SECONDS));
                await(label+"-observed",8);
            } finally { gate.release.countDown(); }
            var result = winner.get(10,SECONDS);
            if (held==INVOICE_APPROVED) {
                var failure = assertThrows(ExecutionException.class,()->waiter.get(10,SECONDS));
                assertEquals(Conflict.class,failure.getCause().getClass());
            } else assertEquals(result,waiter.get(10,SECONDS));
            return result;
        } finally {
            gate.release.countDown();
            gate.held = null;
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10,SECONDS));
        }
    }

    @Test @Order(1) void concurrentReferralAndReplay() throws Exception {
        assertEquals(0,completed);
        Supplier<InvoiceReviews.Summary> request = () -> as(owner,()->requests.create(incident));
        var result = race("referral",INVOICE_REVIEW_REQUESTED,request,request);
        assertEquals(result,request.get());
        assertEquals(PENDING_REVIEW,result.status());
        id = Long.parseLong(result.reviewId());
        assertEquals(1,count("invoice_review"));
        assertEquals(1,count("approval_assignment"));
        assertEquals(1,count("audit_event WHERE action_type='INVOICE_REVIEW_REQUESTED'"));
        completed++;
    }

    @Test @Order(2) void roleAndScopeRequired() {
        assertEquals(1,completed);
        var c = action(START);
        assertThrows(AccessDeniedException.class,()->as(owner,()->reviews.decide(id,c)));
        assertThrows(Hidden.class,()->as(other,()->reviews.decide(id,c)));
        assertThrows(Hidden.class,()->as(other,()->reviews.detail(id)));
        assertTrue(as(other,()->reviews.list(0)).items().isEmpty());
        assertEquals(0,count("invoice_review_decision"));
        completed++;
    }

    @Test @Order(3) void partialReceiptBlocksApproval() {
        assertEquals(2,completed);
        assertEquals(UNDER_REVIEW,decide(action(START)).status());
        var basis = detail().evidence();
        assertEquals(Match.MISMATCH,basis.match());
        assertEquals("700.0000",basis.received());
        stale = detail().evidenceVersion();
        assertThrows(Conflict.class,()->decide(action(APPROVE)));
        assertEquals(UNDER_REVIEW,detail().review().status());
        completed++;
    }

    @Test @Order(4) void updatedReceiptsInvalidatePriorEvidence() {
        assertEquals(3,completed);
        demo.complete(first);
        assertEquals(Match.MATCHED,detail().evidence().match());
        assertTrue(detail().financialChecksPassed());
        assertThrows(Conflict.class,()->decide(new Command(APPROVE,"Old evidence",stale)));
        assertEquals(Match.MISMATCH,detail().history().getFirst().evidence().match());
        completed++;
    }

    @Test @Order(5) void mandatoryAuditRollback() {
        assertEquals(4,completed);
        int before = count("audit_event");
        var c = action(APPROVE);
        gate.fail = true;
        try { assertThrows(AuditFailure.class,()->decide(c)); } finally { gate.fail=false; }
        assertEquals(before,count("audit_event"));
        assertEquals(UNDER_REVIEW,detail().review().status());
        assertEquals(1,count("invoice_review_decision"));
        completed++;
    }

    @Test @Order(6) void approvalWinsConflictingRejection() throws Exception {
        assertEquals(5,completed);
        var approve = action(APPROVE);
        var reject = action(REJECT);
        assertEquals(APPROVED,race("terminal",INVOICE_APPROVED,()->decide(approve),()->decide(reject)).status());
        assertEquals(APPROVED,detail().review().status());
        assertEquals(2,count("invoice_review_decision"));
        assertEquals(1,count("audit_event WHERE action_type='INVOICE_APPROVED'"));
        assertEquals(0,count("audit_event WHERE action_type='INVOICE_REJECTED'"));
        completed++;
    }

    @Test @Order(7) void quantityMatchDoesNotAuthorizeInconsistentMoney() {
        assertEquals(6,completed);
        long next = new SimulatedDelivery(app).command(disputed,secret,DeliveryIncidentCreator.Status.CREATED).incidentId();
        var creator = app.getBean(CredentialService.class).authenticate("sim.disputed",secret);
        id = Long.parseLong(as(creator,()->requests.create(next)).reviewId());
        assertEquals(UNDER_REVIEW,decide(action(START)).status());
        demo.complete(disputed);
        var current = detail();
        assertEquals(Match.MATCHED,current.evidence().match());
        assertFalse(current.financialChecksPassed());
        var c = action(APPROVE);
        assertThrows(Conflict.class,()->decide(c));
        assertEquals(REJECTED,decide(new Command(REJECT,"Invoice total exceeds line amount",current.evidenceVersion())).status());
        assertEquals(4,count("invoice_review_decision"));
        completed++;
    }

    @Test @Order(8) void revokedAssignmentBlocksPriorPrincipal() {
        assertEquals(7,completed);
        long next = new SimulatedDelivery(app).command(second,secret,DeliveryIncidentCreator.Status.CREATED).incidentId();
        var creator = app.getBean(CredentialService.class).authenticate("sim.two",secret);
        id = Long.parseLong(as(creator,()->requests.create(next)).reviewId());
        var c = action(START);
        assertEquals(1,setup.update("UPDATE approval_assignment SET active=0 WHERE invoice_review_id=?",id));
        assertThrows(Hidden.class,()->decide(c));
        assertEquals(4,count("invoice_review_decision"));
        completed++;
    }

    @Test @Order(9) void revokedMembershipBlocksPriorPrincipal() {
        assertEquals(8,completed);
        // Isolate the role gate from the preceding assignment gate on this disposable fixture.
        assertEquals(1,setup.update("UPDATE approval_assignment SET active=1 WHERE invoice_review_id=?",id));
        var current = action(START);
        assertEquals(1,setup.update("""
            UPDATE user_role SET role_id=(SELECT role_id FROM `role` WHERE role_code='WAREHOUSE_MANAGER')
            WHERE user_id=? AND role_id=(SELECT role_id FROM `role` WHERE role_code='AUTHORIZED_FINANCE_USER')
            """,reviewer));
        assertThrows(AccessDeniedException.class,()->decide(current));
        assertThrows(AccessDeniedException.class,()->as(finance,()->reviews.list(0)));
        assertEquals(1,count("invoice_review WHERE review_status='PENDING_REVIEW'"));
    }
}
