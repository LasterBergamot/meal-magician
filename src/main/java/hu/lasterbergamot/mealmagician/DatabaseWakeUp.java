package hu.lasterbergamot.mealmagician;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/**
 * Wakes the database at the very start of the program, while Spring is still loading.
 *
 * <p>In production both the app and its Neon database sleep when nobody uses them (PLAN.md D11).
 * Spring opens its first connection only after several seconds of loading, and the database would
 * start to wake only then. Opening one connection on a second thread at once lets the two wait
 * times overlap (#211). The connection is closed again straight away: this class only wakes the
 * database, and the connection pool makes its own connections later.
 *
 * <p>It runs once per start and never repeats, so it does not keep the database awake. A failure is
 * ignored on purpose: the pool connects again a few seconds later and reports a real problem
 * properly. Nothing is logged either, because the driver's message can contain the address.
 */
final class DatabaseWakeUp {

  /** How long the attempt may take, in seconds; far more than the few seconds Neon needs. */
  private static final String TIMEOUT_SECONDS = "20";

  private final Connector connector;

  /**
   * Creates the helper.
   *
   * @param connector opens the connection; {@code DriverManager::getConnection} outside tests
   */
  DatabaseWakeUp(Connector connector) {
    this.connector = connector;
  }

  /**
   * Starts waking the database and returns at once.
   *
   * @param environment the environment variables. Only a Postgres address in {@code
   *     SPRING_DATASOURCE_URL} starts anything, so development on H2, the tests and the training
   *     run in the image build are left alone.
   * @return the thread that connects, or empty if there is no Postgres address
   */
  Optional<Thread> start(Map<String, String> environment) {
    String url = environment.getOrDefault("SPRING_DATASOURCE_URL", "");
    if (!url.startsWith("jdbc:postgresql:")) {
      return Optional.empty();
    }
    Properties properties = new Properties();
    properties.setProperty("user", environment.getOrDefault("SPRING_DATASOURCE_USERNAME", ""));
    properties.setProperty("password", environment.getOrDefault("SPRING_DATASOURCE_PASSWORD", ""));
    properties.setProperty("connectTimeout", TIMEOUT_SECONDS);
    properties.setProperty("loginTimeout", TIMEOUT_SECONDS);
    // A daemon thread, so a hanging attempt can never keep a stopping program alive.
    return Optional.of(
        Thread.ofPlatform().daemon().name("database-wake-up").start(() -> wake(url, properties)));
  }

  private void wake(String url, Properties properties) {
    try {
      connector.connect(url, properties).close();
    } catch (SQLException | RuntimeException ignored) {
      // See the class comment: the connection pool reports a database that stays unreachable.
    }
  }

  /** Opens a database connection; the same shape as {@code DriverManager.getConnection}. */
  @FunctionalInterface
  interface Connector {

    /**
     * Opens a connection.
     *
     * @param url the JDBC address
     * @param properties the user, the password and the time limits
     * @return an open connection
     * @throws SQLException if the database cannot be reached or refuses the sign-in
     */
    Connection connect(String url, Properties properties) throws SQLException;
  }
}
