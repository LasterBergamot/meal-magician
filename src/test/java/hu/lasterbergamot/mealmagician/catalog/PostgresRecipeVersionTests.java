package hu.lasterbergamot.mealmagician.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.persistence.AbstractPostgresIntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recipe file changes raise a meal's version on the real database. The test is <b>not</b>
 * transactional: every service call commits on its own, as a web request does, because the version
 * increment is a database update that a rolled-back test transaction would hide.
 */
@Tag("integration")
class PostgresRecipeVersionTests extends AbstractPostgresIntegrationTest {

  @Autowired private MealService meals;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;

  private static RecipeFile file(String suffix) {
    return new RecipeFile("file-id-" + suffix, "Name " + suffix + ".pdf", "application/pdf");
  }

  private long storedVersion(long mealId) {
    return jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
  }

  @Test
  void eachFileChangeCommitsOneNewVersionAndAnOldFormIsRefused() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    long anna = HouseholdTestSupport.insertUser(jdbc, "pg-rec-" + tag);
    long home = transactions.execute(status -> households.create(anna, "Rec " + tag).id());
    try {
      long stew = meals.quickAdd(anna, home, "Stew").id();
      long opened = meals.find(anna, home, stew).version();

      MealView added = meals.addRecipe(anna, home, stew, file("aaaaaa"));
      MealView again = meals.addRecipe(anna, home, stew, file("aaaaaa"));
      MealView second = meals.addRecipe(anna, home, stew, file("bbbbbb"));
      MealView removed = meals.removeRecipe(anna, home, stew, "file-id-aaaaaa");
      meals.refreshRecipeNames(anna, home, java.util.Map.of("file-id-bbbbbb", "Renamed.pdf"));

      assertThat(added.version()).isEqualTo(opened + 1);
      assertThat(again.version()).isEqualTo(opened + 1);
      assertThat(second.version()).isEqualTo(opened + 2);
      assertThat(removed.version()).isEqualTo(opened + 3);
      assertThat(storedVersion(stew)).isEqualTo(opened + 3);
      assertThat(meals.find(anna, home, stew).recipes())
          .containsExactly(new RecipeFile("file-id-bbbbbb", "Renamed.pdf", "application/pdf"));
      assertThatThrownBy(() ->
              meals.edit(anna, home, stew, new MealDetails("Stew", null, null, List.of()), opened))
          .isInstanceOf(OptimisticLockingFailureException.class);

      MealView edited =
          meals.edit(
              anna,
              home,
              stew,
              new MealDetails("Stew", null, null, null, null, null, List.of(file("cccccc"))),
              opened + 3);
      assertThat(edited.version()).isEqualTo(opened + 4);
      assertThat(storedVersion(stew)).isEqualTo(opened + 4);
    } finally {
      jdbc.update("delete from household where id = ?", home);
      jdbc.update("delete from app_user where id = ?", anna);
    }
  }
}
