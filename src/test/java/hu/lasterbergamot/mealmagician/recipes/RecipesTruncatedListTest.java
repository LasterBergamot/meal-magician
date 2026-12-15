package hu.lasterbergamot.mealmagician.recipes;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** A list cut at its limit says so, and never calls a file outside it missing. */
@SpringBootTest(properties = "mm.recipes.max-files=2")
@ActiveProfiles({"dev", "fake-drive"})
class RecipesTruncatedListTest {

  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  @Test
  void aCutListFlagsTheStatusAndKeepsUnlistedFilesUnknown() {
    long user = HouseholdTestSupport.insertUser(jdbc, "recipes-cut");
    long household = households.create(user, "Cut").id();
    recipes.connect(user, "cut@example.com", household, FakeDriveGateway.ALPHA);

    FolderStatus status = recipes.status(user, household);
    var states = recipes.check(user, household, List.of("fakefile-husleves", "fakefile-lasagne"));

    assertThat(status.truncated()).isTrue();
    assertThat(status.fileCount()).isEqualTo(2);
    assertThat(states.get("fakefile-husleves")).isIn(FileState.OK, FileState.UNKNOWN);
    assertThat(states.get("fakefile-lasagne")).isEqualTo(FileState.UNKNOWN);
    assertThat(states.values()).contains(FileState.OK);
  }
}
