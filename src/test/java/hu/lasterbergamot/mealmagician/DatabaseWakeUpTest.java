package hu.lasterbergamot.mealmagician;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The database is woken once, only for Postgres, and never at the cost of the start itself. */
class DatabaseWakeUpTest {

  private static final String URL = "jdbc:postgresql://db.example.test/meals";

  @Test
  void aPostgresAddressIsConnectedToOnceWithTheAppsOwnUserAndClosedAgain() throws Exception {
    Connection connection = mock(Connection.class);
    AtomicReference<String> address = new AtomicReference<>();
    AtomicReference<Properties> sent = new AtomicReference<>();
    DatabaseWakeUp wakeUp =
        new DatabaseWakeUp((url, properties) -> {
          assertThat(address.getAndSet(url)).as("connects only once").isNull();
          sent.set(properties);
          return connection;
        });

    Thread thread =
        wakeUp
            .start(
                Map.of(
                    "SPRING_DATASOURCE_URL", URL,
                    "SPRING_DATASOURCE_USERNAME", "cook",
                    "SPRING_DATASOURCE_PASSWORD", "secret"))
            .orElseThrow();

    assertThat(thread.join(Duration.ofSeconds(5))).isTrue();
    assertThat(address).hasValue(URL);
    assertThat(sent.get()).containsEntry("user", "cook").containsEntry("password", "secret");
    assertThat(sent.get()).containsKeys("connectTimeout", "loginTimeout");
    verify(connection).close();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "jdbc:h2:mem:mealmagician"})
  void anythingButPostgresIsLeftAlone(String url) {
    DatabaseWakeUp wakeUp = new DatabaseWakeUp(DatabaseWakeUpTest::mustNotConnect);

    assertThat(wakeUp.start(Map.of("SPRING_DATASOURCE_URL", url))).isEmpty();
    assertThat(wakeUp.start(Map.of())).isEmpty();
  }

  @Test
  void aRefusedConnectionEndsQuietly() throws Exception {
    AtomicReference<Throwable> escaped = new AtomicReference<>();
    CountDownLatch handlerIsSet = new CountDownLatch(1);
    DatabaseWakeUp wakeUp =
        new DatabaseWakeUp((url, properties) -> {
          Thread.currentThread().setUncaughtExceptionHandler((t, error) -> escaped.set(error));
          handlerIsSet.countDown();
          throw new SQLException("refused");
        });

    Thread thread = wakeUp.start(Map.of("SPRING_DATASOURCE_URL", URL)).orElseThrow();

    assertThat(thread.join(Duration.ofSeconds(5))).isTrue();
    assertThat(handlerIsSet.getCount()).isZero();
    assertThat(escaped).hasNullValue();
  }

  @Test
  void aSlowDatabaseDoesNotHoldUpTheStart() throws Exception {
    CountDownLatch databaseAwake = new CountDownLatch(1);
    DatabaseWakeUp wakeUp =
        new DatabaseWakeUp((url, properties) -> {
          awaitUninterrupted(databaseAwake);
          return mock(Connection.class);
        });

    Thread thread = wakeUp.start(Map.of("SPRING_DATASOURCE_URL", URL)).orElseThrow();

    // start() has returned while the connection is still being opened.
    assertThat(thread.isAlive()).isTrue();
    assertThat(thread.isDaemon()).isTrue();
    databaseAwake.countDown();
    assertThat(thread.join(Duration.ofSeconds(5))).isTrue();
  }

  private static Connection mustNotConnect(String url, Properties properties) {
    throw new AssertionError("no connection expected");
  }

  private static void awaitUninterrupted(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
