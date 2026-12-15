package hu.lasterbergamot.mealmagician.recipes;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.catalog.RecipeFileLookup;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.GoogleDriveGateway;
import hu.lasterbergamot.mealmagician.shared.web.RecipesSwitchSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * With the switch on and no {@code fake-drive} profile the real Drive client is wired. Creating it
 * makes no call (the token is fetched on first use), so the test never reaches Google.
 */
@SpringBootTest(properties = {"mm.recipes.enabled=true", "mm.recipes.account=svc@example.invalid"})
@ActiveProfiles("dev")
class RecipesRealGatewayWiringTest {

  @Autowired private DriveGateway gateway;
  @Autowired private RecipeFileLookup lookup;
  @Autowired private RecipesSwitchSource switchSource;
  @Autowired private RecipeService recipes;

  @Test
  void theRealClientTheCatalogLookupAndTheSwitchAreWired() {
    assertThat(gateway).isInstanceOf(GoogleDriveGateway.class);
    assertThat(lookup).isNotNull();
    assertThat(switchSource.enabled()).isTrue();
    assertThat(recipes.enabled()).isTrue();
  }
}
