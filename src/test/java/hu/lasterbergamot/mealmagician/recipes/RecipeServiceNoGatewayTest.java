package hu.lasterbergamot.mealmagician.recipes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.household.HouseholdRole;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.recipes.internal.ConnectedFolder;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.IndexedFile;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipeFolderStore;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipeIndex;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipesProperties;
import hu.lasterbergamot.mealmagician.recipes.internal.Snapshot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * The impossible-but-guarded state "the module is on but no Drive client exists": nothing breaks
 * with an unexpected exception, Drive is simply unavailable.
 */
class RecipeServiceNoGatewayTest {

  private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

  @SuppressWarnings("unchecked")
  private final ObjectProvider<DriveGateway> noGateway = mock(ObjectProvider.class);

  private final HouseholdService households = mock(HouseholdService.class);
  private final RecipeFolderStore folders = mock(RecipeFolderStore.class);
  private final RecipeIndex index = mock(RecipeIndex.class);
  private final RecipeService recipes =
      new RecipeService(
          new RecipesProperties(
              true,
              "x",
              Duration.ofSeconds(5),
              Duration.ofSeconds(20),
              Duration.ofMinutes(10),
              Duration.ofMinutes(1),
              10,
              10),
          households,
          mock(MealService.class),
          folders,
          index,
          noGateway,
          Clock.fixed(NOW, java.time.ZoneOffset.UTC));

  RecipeServiceNoGatewayTest() {
    when(noGateway.getIfAvailable()).thenReturn(null);
    when(households.require(anyLong(), anyLong()))
        .thenReturn(new CurrentHousehold(1, "Home", HouseholdRole.OWNER));
    when(folders.find(anyLong()))
        .thenReturn(Optional.of(new ConnectedFolder(1, "folder-id-001", "Folder", NOW)));
    Snapshot snapshot =
        new Snapshot(
            "folder-id-001",
            Map.of(
                "file-id-0001",
                IndexedFile.of("file-id-0001", "Leves", "application/pdf", "", NOW)),
            NOW,
            NOW.plusSeconds(60),
            false,
            false);
    when(index.access(anyLong(), anyString())).thenReturn(new RecipeIndex.Access(snapshot, false));
  }

  @Test
  void connectingIsUnavailable() {
    assertThatThrownBy(() -> recipes.connect(1, "a@example.com", 1, "folder-id-001"))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void aTextSearchFailsSoftlyAndKeepsTheNameMatches() {
    RecipeSearchResult result = recipes.search(1, 1, "leves", null, 5);

    assertThat(result.textSearchFailed()).isTrue();
    assertThat(result.hits()).hasSize(1);
    assertThat(List.of(result.connected(), result.unavailable())).containsExactly(true, false);
  }
}
