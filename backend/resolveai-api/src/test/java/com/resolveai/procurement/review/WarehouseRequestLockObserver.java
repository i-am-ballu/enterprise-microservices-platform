package com.resolveai.procurement.review;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.concurrent.*;

import static java.util.concurrent.TimeUnit.*;
import static org.junit.jupiter.api.Assertions.*;

/** One private socket session. No caller-supplied SQL or worker credentials. */
final class WarehouseRequestLockObserver implements AutoCloseable {
    static final String UUID = "42ed0eb8-0385-11f2-a9e2-bc1d5866f599";
    static final Path DIR = Path.of("/private/tmp/resolveai-v14-k2.z7BhHF4I");
    private final Process client;
    private final BufferedWriter input;
    private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
    private final long observerId;

    record Target(Path directory, String uuid, long pid) {
        static Target fresh(Map<String, String> env) {
            String dir = env.getOrDefault("V14_DISPOSABLE_DIR", "");
            String uuid = env.getOrDefault("V14_DISPOSABLE_SERVER_UUID", "");
            String pid = env.getOrDefault("V14_DISPOSABLE_PID", "");
            if (!"YES".equals(env.get("V14_DISPOSABLE_AUTHORIZED"))
                    || !"YES".equals(env.get("V14_L4_OBSERVER_AUTHORIZED"))
                    || env.containsKey("V14_RACE_DIAGNOSTIC_AUTHORIZED")
                    || !dir.matches("/private/tmp/resolveai-v14-l4[.][a-zA-Z0-9]{8,32}")
                    || !pid.matches("[1-9][0-9]{0,8}") || pid.equals("70063")
                    || !uuid.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                    || uuid.equals(UUID) || uuid.equals("c1f20aaa-0381-11f2-a5c0-6ddb078daec2")
                    || uuid.equals(new java.util.UUID(0, 0).toString())) {
                throw new IllegalStateException("Fresh authorized L4 environment required");
            }
            return new Target(Path.of(dir), uuid, Long.parseLong(pid));
        }

        void verify() {
            try {
                assertEquals(directory, directory.toRealPath());
                for (String name : List.of("", "data", "admin.cnf", "probe.cnf", "mysql.sock", "mysql.pid", "data/auto.cnf")) {
                    Path file = directory.resolve(name);
                    assertEquals(file, file.toRealPath());
                    assertEquals(System.getProperty("user.name"), Files.getOwner(file).getName());
                    boolean folder = name.isEmpty() || name.equals("data");
                    assertEquals(folder ? "rwx------" : "rw-------",
                            PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
                    if (name.equals("mysql.sock")) {
                        assertEquals(0140000, (int) Files.getAttribute(file, "unix:mode") & 0170000);
                    } else {
                        assertTrue(folder ? Files.isDirectory(file) : Files.isRegularFile(file));
                    }
                }
                assertEquals(Long.toString(pid), Files.readString(directory.resolve("mysql.pid")).strip());
                assertTrue(Files.readAllLines(directory.resolve("data/auto.cnf")).contains("server-uuid=" + uuid));
                var process = ProcessHandle.of(pid).orElseThrow();
                assertTrue(process.isAlive());
                assertTrue(Files.isSameFile(Path.of(process.info().command().orElseThrow()),
                        Path.of("/usr/local/mysql/bin/mysqld")));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
    }

    private static Target diagnostic() {
        assertEquals("YES", System.getenv("V14_RACE_DIAGNOSTIC_AUTHORIZED"));
        assertEquals(UUID, System.getenv("V14_DISPOSABLE_SERVER_UUID"));
        return new Target(DIR, UUID, 70063);
    }

    static void guard() {
        diagnostic().verify();
    }

    WarehouseRequestLockObserver() throws Exception {
        this(diagnostic());
    }

    static WarehouseRequestLockObserver acceptance() throws Exception {
        return new WarehouseRequestLockObserver(Target.fresh(System.getenv()));
    }

    private WarehouseRequestLockObserver(Target target) throws Exception {
        target.verify();
        Path directory = target.directory();
        var builder = new ProcessBuilder("/usr/local/mysql/bin/mysql", "--defaults-file=" + directory.resolve("admin.cnf"),
                "--no-login-paths", "--protocol=SOCKET", "--socket=" + directory.resolve("mysql.sock"),
                "--skip-reconnect", "--unbuffered", "-BN");
        builder.environment().clear();
        builder.environment().put("HOME", directory.toString());
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        client = builder.start();
        input = client.outputWriter();
        Thread.startVirtualThread(() -> {
            try (var output = client.inputReader()) {
                output.lines().forEach(lines::add);
            } catch (IOException | UncheckedIOException failure) {
                lines.add("READ_FAILED");
            } finally {
                lines.add("EOF");
            }
        });
        try {
            var result = read("""
                    SELECT CONNECTION_ID(),PS_CURRENT_THREAD_ID(),@@server_uuid,@@port,@@socket,@@datadir,
                           CURRENT_USER(),VERSION(),@@performance_schema,@@bind_address,@@pid_file
                    """);
            assertEquals(1, result.size());
            String[] fields = result.getFirst().split("\t");
            assertArrayEquals(new String[]{target.uuid(),"13308",directory + "/mysql.sock",directory + "/data/","root@localhost",
                    "26.7.0","1","127.0.0.1",directory + "/mysql.pid"}, Arrays.copyOfRange(fields, 2, fields.length));
            observerId = Long.parseLong(fields[0]);
            System.out.println("Socket observer connection/thread " + observerId + "/" + fields[1]);
        } catch (Throwable failure) {
            close();
            throw failure;
        }
    }

    private List<String> read(String query) throws Exception {
        return read(query, System.nanoTime() + SECONDS.toNanos(2));
    }

    private List<String> read(String query, long deadline) throws Exception {
        input.write(query + ";\nSELECT 'END_SAMPLE';\n");
        input.flush();
        var rows = new ArrayList<String>();

        while (true) {
            String line = lines.poll(deadline - System.nanoTime(), NANOSECONDS);
            if (line == null || line.equals("EOF") || line.equals("READ_FAILED")) {
                throw new IOException("Private observer timed out or disconnected");
            }
            if (line.equals("END_SAMPLE")) {
                return rows;
            }
            rows.add(line);
        }
    }

    // Preserve even unmapped engine edges. Never select lock data, SQL text or query parameters.
    private static final String SAMPLE = """
            SELECT 'edge',UTC_TIMESTAMP(6),w.engine,w.requesting_engine_transaction_id,w.blocking_engine_transaction_id,
                   w.requesting_thread_id,w.blocking_thread_id,r.processlist_id,b.processlist_id,
                   x.object_name,x.index_name,x.lock_type,x.lock_mode,x.lock_status,
                   y.object_name,y.index_name,y.lock_type,y.lock_mode,y.lock_status
            FROM performance_schema.data_lock_waits w
            LEFT JOIN performance_schema.threads r ON r.thread_id=w.requesting_thread_id
            LEFT JOIN performance_schema.threads b ON b.thread_id=w.blocking_thread_id
            LEFT JOIN performance_schema.data_locks x
              ON x.engine=w.engine AND x.engine_lock_id=w.requesting_engine_lock_id
            LEFT JOIN performance_schema.data_locks y
              ON y.engine=w.engine AND y.engine_lock_id=w.blocking_engine_lock_id;
            SELECT 'worker',UTC_TIMESTAMP(6),t.processlist_id,t.thread_id,i.trx_id,i.trx_state,i.trx_started,
                   i.trx_wait_started,e.state,e.isolation_level,e.timer_start,e.timer_wait,
                   s.event_id,s.timer_start,s.timer_wait,s.digest,s.digest_text
            FROM performance_schema.threads t
            LEFT JOIN information_schema.innodb_trx i ON i.trx_mysql_thread_id=t.processlist_id
            LEFT JOIN performance_schema.events_transactions_current e ON e.thread_id=t.thread_id
            LEFT JOIN performance_schema.events_statements_current s ON s.thread_id=t.thread_id AND s.end_event_id IS NULL
            WHERE t.processlist_id IN (%d,%d)
            """;

    void sample(long blocker, long waiter) throws Exception {
        assertNotEquals(observerId, blocker);
        assertNotEquals(observerId, waiter);
        var rows = read(SAMPLE.formatted(blocker, waiter));
        rows.forEach(System.out::println);
        assertEquals(2, rows.stream().filter(row -> row.startsWith("worker\t")).count());
    }

    enum Scope {
        GRN("goods_receipt_note", "PRIMARY"),
        INCIDENT_HEADER("goods_receipt_note", "idx_grn_order_supplier"),
        MEMBERSHIP("user_role", "PRIMARY"),
        REQUEST("warehouse_receipt_review", "uq_receipt_review_request");

        final String table;
        final String index;

        Scope(String table, String index) {
            this.table = table;
            this.index = index;
        }

        static Scope forScenario(String scenario) {
            return switch (scenario) {
                case "stale", "replay", "rollback" -> GRN;
                case "different-grn" -> REQUEST;
                default -> throw new IllegalArgumentException("Unknown race");
            };
        }
    }

    // Thread attribution is diagnostic only. Bind each edge to both engine locks and live transactions.
    private static final String ENGINE = """
            SELECT r.trx_id,b.trx_id,r.trx_mysql_thread_id,b.trx_mysql_thread_id,
                   r.trx_state,b.trx_state,x.object_schema,x.object_name,x.index_name,
                   x.lock_type,y.lock_type,x.lock_status,y.lock_status,x.lock_mode,y.lock_mode,
                   w.requesting_thread_id,w.blocking_thread_id,rt.processlist_id,bt.processlist_id
            FROM performance_schema.data_lock_waits w
            JOIN information_schema.innodb_trx r
              ON r.trx_id=CAST(w.requesting_engine_transaction_id AS CHAR)
            JOIN information_schema.innodb_trx b
              ON b.trx_id=CAST(w.blocking_engine_transaction_id AS CHAR)
            JOIN performance_schema.data_locks x
              ON x.engine=w.engine AND x.engine_lock_id=w.requesting_engine_lock_id
             AND x.engine_transaction_id=w.requesting_engine_transaction_id
            JOIN performance_schema.data_locks y
              ON y.engine=w.engine AND y.engine_lock_id=w.blocking_engine_lock_id
             AND y.engine_transaction_id=w.blocking_engine_transaction_id
            LEFT JOIN performance_schema.threads rt ON rt.thread_id=w.requesting_thread_id
            LEFT JOIN performance_schema.threads bt ON bt.thread_id=w.blocking_thread_id
            WHERE w.engine='INNODB'
              AND b.trx_mysql_thread_id=%d AND r.trx_mysql_thread_id=%d
              AND r.trx_mysql_thread_id<>b.trx_mysql_thread_id AND r.trx_id<>b.trx_id
              AND r.trx_state='LOCK WAIT' AND b.trx_state='RUNNING'
              AND x.object_schema='resolveai_v14_rehearsal' AND y.object_schema=x.object_schema
              AND x.object_name='%s' AND y.object_name=x.object_name
              AND x.index_name='%s' AND y.index_name=x.index_name
              AND x.lock_type='RECORD' AND y.lock_type='RECORD'
              AND x.lock_status='WAITING' AND y.lock_status='GRANTED'
            """;

    record Dependency(long blocker, long waiter, Scope scope) {
        Dependency {
            if (blocker <= 0 || waiter <= 0 || blocker == waiter || scope == null) {
                throw new IllegalArgumentException("Distinct positive worker IDs required");
            }
        }

        String query() {
            return ENGINE.formatted(blocker, waiter, scope.table, scope.index);
        }

        boolean matches(String row) {
            String[] v = row.split("\t", -1);
            if (v.length != 19) {
                throw new IllegalArgumentException("Malformed lock observation");
            }
            for (int i = 15; i < 19; i++) {
                if (!v[i].equals("NULL") && !v[i].matches("[1-9][0-9]*")) {
                    throw new IllegalArgumentException("Malformed thread observation");
                }
            }
            return v[0].matches("[1-9][0-9]*") && v[1].matches("[1-9][0-9]*") && !v[0].equals(v[1])
                    && v[2].equals(Long.toString(waiter)) && v[3].equals(Long.toString(blocker))
                    && v[4].equals("LOCK WAIT") && v[5].equals("RUNNING")
                    && v[6].equals("resolveai_v14_rehearsal")
                    && v[7].equals(scope.table) && v[8].equals(scope.index)
                    && v[9].equals("RECORD") && v[10].equals("RECORD")
                    && v[11].equals("WAITING") && v[12].equals("GRANTED")
                    && v[13].matches("[A-Z_]+(,[A-Z_]+)*") && v[14].matches("[A-Z_]+(,[A-Z_]+)*")
                    && !v[13].equals("NULL") && !v[14].equals("NULL");
        }
    }

    static long remaining(long deadline) throws TimeoutException {
        long left = deadline - System.nanoTime();
        if (left <= 0) {
            throw new TimeoutException("No verified engine lock wait within eight seconds");
        }
        return left;
    }

    void await(Dependency edge) throws Exception {
        assertNotEquals(observerId, edge.blocker());
        assertNotEquals(observerId, edge.waiter());
        long deadline = System.nanoTime() + SECONDS.toNanos(8);
        String query = edge.query();
        while (true) {
            // Bound both pipe writes and reads, even if the CLI stops consuming input.
            var task = new FutureTask<>(() -> read(query, deadline));
            Thread writer = Thread.startVirtualThread(task);
            List<String> rows;
            try {
                rows = task.get(remaining(deadline), NANOSECONDS);
            } catch (ExecutionException failure) {
                throw new IOException("Engine observer failed", failure.getCause());
            } finally {
                if (!task.isDone()) {
                    task.cancel(true);
                    writer.interrupt();
                }
            }
            for (String row : rows) {
                assertTrue(edge.matches(row), "Invalid engine dependency");
            }
            remaining(deadline);
            if (!rows.isEmpty()) {
                rows.forEach(row -> System.out.println("Engine dependency " + row));
                return;
            }
            NANOSECONDS.sleep(Math.min(MILLISECONDS.toNanos(25), remaining(deadline)));
        }
    }

    @Override
    public void close() {
        client.destroyForcibly(); // Only the observer CLI child, never mysqld.
        try {
            assertTrue(client.waitFor(2, SECONDS), "Observer cleanup timeout");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during observer cleanup", failure);
        }
    }
}
