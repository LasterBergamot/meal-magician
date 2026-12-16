package hu.lasterbergamot.mealmagician.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.persistence.AbstractPostgresIntegrationTest;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two changes to one meal that overlap in time, on the real database (#241): the second one waits
 * for the first and then works with its result. Not transactional, because the point is separate
 * transactions. Each test keeps the first transaction open until Postgres reports that the second
 * one waits for a lock, so the overlap does not depend on timing.
 */
@Tag("integration")
class PostgresMealOverlapTests extends AbstractPostgresIntegrationTest {

  private static final RecipeFile FILE =
      new RecipeFile("file-id-overlap", "Overlap.pdf", "application/pdf");

  @Autowired private MealService meals;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;

  private final ExecutorService second = Executors.newSingleThreadExecutor();

  private long anna;
  private long home;
  private MealView stew;

  @BeforeEach
  void aMeal() {
    anna = HouseholdTestSupport.insertUser(jdbc, "pg-overlap");
    home = households.create(anna, "Pg overlap").id();
    stew = meals.quickAdd(anna, home, "Stew");
  }

  @AfterEach
  void cleanUp() throws InterruptedException {
    second.shutdown();
    assertThat(second.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
    jdbc.update("delete from household where id = ?", home);
    jdbc.update("delete from app_user where id = ?", anna);
  }

  /**
   * Runs {@code first} and, before it commits, starts {@code other} in another transaction and
   * waits until the database says that it is blocked.
   */
  private <T> Future<T> overlap(Runnable first, Callable<T> other) {
    return transactions.execute(status -> {
      first.run();
      Integer firstSession = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
      Future<T> result = second.submit(other);
      awaitBlockedBy(firstSession);
      return result;
    });
  }

  private void awaitBlockedBy(int session) {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (jdbc.queryForObject(
            "select count(*) from pg_locks where not granted and ? = any(pg_blocking_pids(pid))",
            Integer.class,
            session)
        == 0) {
      assertThat(System.nanoTime())
          .as("the second change waits for the first")
          .isLessThan(deadline);
      Thread.onSpinWait();
    }
  }

  private MealView stored() {
    return meals.find(anna, home, stew.id());
  }

  @Test
  void addingTheSameFileTwiceAtOnceLeavesOneLinkAndNoError() throws Exception {
    Future<MealView> again =
        overlap(
            () -> meals.addRecipe(anna, home, stew.id(), FILE),
            () -> meals.addRecipe(anna, home, stew.id(), FILE));

    assertThat(again.get(20, TimeUnit.SECONDS).recipes()).containsExactly(FILE);
    assertThat(stored().recipes()).containsExactly(FILE);
    assertThat(stored().version()).isEqualTo(stew.version() + 1);
  }

  @Test
  void theSecondOfTwoOverlappingEditsFromTheSameFormIsRefused() {
    Future<MealView> other =
        overlap(
            () ->
                meals.edit(
                    anna,
                    home,
                    stew.id(),
                    new MealDetails("Stew", null, List.of("quick")),
                    stew.version()),
            () ->
                meals.edit(
                    anna,
                    home,
                    stew.id(),
                    new MealDetails("Stew", null, List.of("slow")),
                    stew.version()));

    assertThatThrownBy(() -> other.get(20, TimeUnit.SECONDS))
        .hasCauseInstanceOf(OptimisticLockingFailureException.class);
    assertThat(stored().tags()).containsExactly("quick");
  }

  @Test
  void archivingDuringAnEditWaitsAndKeepsBothChanges() throws Exception {
    Future<MealView> archived =
        overlap(
            () ->
                meals.edit(
                    anna,
                    home,
                    stew.id(),
                    new MealDetails("Thick stew", null, List.of()),
                    stew.version()),
            () -> meals.archive(anna, home, stew.id()));

    archived.get(20, TimeUnit.SECONDS);
    assertThat(stored().name()).isEqualTo("Thick stew");
    assertThat(stored().archived()).isTrue();
  }
}
