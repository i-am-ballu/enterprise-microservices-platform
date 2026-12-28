import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;

// Run from backend/resolveai-api with only Connector/J on the classpath.
public final class TestJdbcConnectivity {
    private static final String URL =
            "jdbc:mysql://127.0.0.1:3306/resolveai_test_db?connectionTimeZone=UTC";

    public static void main(String[] args) {
        try {
            boolean compare = Arrays.equals(args, new String[]{"--compare"});
            if (args.length != 0 && !compare) {
                throw new IllegalArgumentException();
            }
            var config = new Properties();
            try (var in = Files.newInputStream(Path.of("src/test/resources/application-test.properties"))) {
                config.load(in);
            }
            if (!URL.equals(config.getProperty("spring.flyway.url"))
                    || !URL.equals(config.getProperty("spring.datasource.url"))) {
                System.err.println("STOP: unexpected test URL. No connection attempted.");
                System.exit(2);
            }
            Class.forName("com.mysql.cj.jdbc.Driver");
            System.out.println("Connector/J " + DriverManager.getDriver(URL).getClass()
                    .getPackage().getImplementationVersion() + " target=" + URL);
            DriverManager.setLoginTimeout(8);
            boolean migration = check("TEST_FLYWAY", "resolveai_test_migrator", compare);
            boolean runtime = check("TEST_DB", "resolveai_test_app", compare);
            if (!migration || !runtime) {
                System.exit(1);
            }
        } catch (Exception ignored) {
            System.err.println("Diagnostic setup failed. Check directory, driver, arguments and terminal.");
            System.exit(2);
        }
    }

    private static boolean check(String prefix, String expected, boolean compare) {
        String user = System.getenv(prefix + "_USERNAME");
        String password = System.getenv(prefix + "_PASSWORD");
        if (!expected.equals(user) || password == null || password.isBlank()) {
            System.err.println(prefix + ": missing credentials or unexpected username. No connection attempted.");
            return false;
        }
        if (compare) {
            var console = System.console();
            if (console == null) {
                throw new IllegalStateException();
            }
            char[] typed = console.readPassword("Enter known CLI password for %s (hidden): ", expected);
            if (typed == null) {
                throw new IllegalStateException();
            }
            try {
                if (!password.contentEquals(java.nio.CharBuffer.wrap(typed))) {
                    System.err.println(prefix + ": input differs from JVM environment. No connection attempted.");
                    return false;
                }
                System.out.println(prefix + ": input matches JVM environment.");
            } finally {
                Arrays.fill(typed, '\0');
            }
        }
        try (var connection = DriverManager.getConnection(URL, user, password);
             var statement = connection.createStatement();
             var row = statement.executeQuery(
                     "SELECT DATABASE(), CURRENT_USER(), USER(), @@server_uuid, @@port, VERSION()")) {
            if (!row.next()) {
                return false;
            }
            System.out.printf("%s DATABASE=%s CURRENT_USER=%s USER=%s UUID=%s PORT=%d VERSION=%s%n",
                    prefix, row.getString(1), row.getString(2), row.getString(3),
                    row.getString(4), row.getInt(5), row.getString(6));
            return "resolveai_test_db".equals(row.getString(1)) && row.getInt(5) == 3306
                    && row.getString(2).startsWith(expected + "@");
        } catch (SQLException ex) {
            System.err.printf("%s SQLSTATE=%s vendorCode=%d%n", prefix, ex.getSQLState(), ex.getErrorCode());
            return false;
        }
    }
}
