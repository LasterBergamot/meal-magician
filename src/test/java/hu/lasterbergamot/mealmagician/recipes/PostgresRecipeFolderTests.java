package hu.lasterbergamot.mealmagician.recipes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.persistence.AbstractPostgresIntegrationTest;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The connected folder on the real database: the entity meets the V16 table, one folder cannot be
 * connected to two households (the unique key reaches the service as {@code TAKEN}) and a folder
 * can be replaced and freed again.
 */
@Tag("integration")
@ActiveProfiles("fake-drive")
class PostgresRecipeFolderTests extends AbstractPostgresIntegrationTest {

  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  /** A person and the household they own. */
  private record Owner(long user, long household) {}

  private Owner newOwner(String label) {
    String tag = label + UUID.randomUUID().toString().substring(0, 8);
    long user = HouseholdTestSupport.insertUser(jdbc, tag);
    long household = transactions.execute(status -> households.create(user, tag).id());
    return new Owner(user, household);
  }

  @Test
  void aFolderIsConnectedReplacedFreedAndNeverSharedByTwoHouseholds() {
    Owner first = newOwner("pg-a");
    Owner second = newOwner("pg-b");
    String email = "owner@example.com";

    recipes.connect(first.user(), email, first.household(), FakeDriveGateway.ALPHA);
    assertThatThrownBy(
            () -> recipes.connect(second.user(), email, second.household(), FakeDriveGateway.ALPHA))
        .isInstanceOfSatisfying(
            FolderRefusedException.class,
            refused -> assertThat(refused.problem()).isEqualTo(FolderProblem.TAKEN));
    recipes.connect(first.user(), email, first.household(), FakeDriveGateway.BRAVO);
    recipes.connect(second.user(), email, second.household(), FakeDriveGateway.ALPHA);

    assertThat(recipes.status(first.user(), first.household()).folderName())
        .isEqualTo("Bravo recipes");
    assertThat(recipes.status(second.user(), second.household()).folderName())
        .isEqualTo("Alpha recipes");
    recipes.disconnect(second.user(), second.household());
    assertThat(recipes.status(second.user(), second.household()).connected()).isFalse();
  }
}
