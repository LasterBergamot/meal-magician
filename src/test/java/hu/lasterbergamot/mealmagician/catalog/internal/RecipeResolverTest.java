package hu.lasterbergamot.mealmagician.catalog.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import hu.lasterbergamot.mealmagician.catalog.InvalidMealException;
import hu.lasterbergamot.mealmagician.catalog.MealProblem;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeFileLookup;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Which posted ids go to Drive and which are taken from the meal, without a web layer. */
class RecipeResolverTest {

  private static final RecipeFile LINKED =
      new RecipeFile("linked-file-1", "Linked.pdf", "application/pdf");
  private static final RecipeFile FRESH =
      new RecipeFile("fresh-file-01", "Fresh.pdf", "application/pdf");

  private final RecipeFileLookup lookup = mock(RecipeFileLookup.class);

  @SuppressWarnings("unchecked")
  private final ObjectProvider<RecipeFileLookup> provider = mock(ObjectProvider.class);

  private RecipeResolver resolver;

  @BeforeEach
  void setUp() {
    when(provider.getIfAvailable()).thenReturn(lookup);
    resolver = new RecipeResolver(provider);
  }

  private static MealProblem problem(Runnable action) {
    return ((InvalidMealException)
            assertThatThrownBy(action::run).isInstanceOf(InvalidMealException.class).actual())
        .problem();
  }

  @Test
  void linkedIdsAreAcceptedWithoutAskingDriveEvenWhileDriveIsDown() {
    when(lookup.find(anyLong(), anyLong(), any()))
        .thenThrow(new RecipesUnavailableException("down", null));

    List<RecipeFile> result = resolver.resolve(1, 2, List.of(LINKED), List.of("linked-file-1"));

    assertThat(result).containsExactly(LINKED);
    verify(lookup, never()).find(anyLong(), anyLong(), any());
  }

  @Test
  void aNewIdIsLookedUpAndTheResultFollowsThePostedOrder() {
    when(lookup.find(1, 2, List.of("fresh-file-01"))).thenReturn(Map.of("fresh-file-01", FRESH));

    List<RecipeFile> result =
        resolver.resolve(
            1, 2, List.of(LINKED), List.of("fresh-file-01", "linked-file-1", "fresh-file-01"));

    assertThat(result).containsExactly(FRESH, LINKED);
  }

  @Test
  void aNewIdWhileDriveIsDownIsUnavailableButItDoesNotLoseTheLinkedOnes() {
    when(lookup.find(anyLong(), anyLong(), any()))
        .thenThrow(new RecipesUnavailableException("down", null));

    assertThat(
            problem(() ->
                resolver.resolve(1, 2, List.of(LINKED), List.of("linked-file-1", "fresh-file-01"))))
        .isEqualTo(MealProblem.RECIPES_UNAVAILABLE);
  }

  @Test
  void withNoLookupBeanANewIdIsUnavailable() {
    when(provider.getIfAvailable()).thenReturn(null);

    assertThat(problem(() -> resolver.resolve(1, 2, List.of(), List.of("fresh-file-01"))))
        .isEqualTo(MealProblem.RECIPES_UNAVAILABLE);
    // Nothing new to look up: the missing bean does not matter.
    assertThat(resolver.resolve(1, 2, List.of(LINKED), List.of("linked-file-1")))
        .containsExactly(LINKED);
  }

  @Test
  void anIdMissingFromTheFolderIsUnknown() {
    when(lookup.find(anyLong(), anyLong(), any())).thenReturn(Map.of());

    assertThat(problem(() -> resolver.resolve(1, 2, List.of(), List.of("fresh-file-01"))))
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
  }

  @Test
  void aMalformedIdIsUnknownAndNeverReachesDrive() {
    assertThat(problem(() -> resolver.resolve(1, 2, List.of(), List.of("bad id/../"))))
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
    assertThat(problem(() -> resolver.resolve(1, 2, List.of(), Arrays.asList((String) null))))
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
    verify(lookup, never()).find(anyLong(), anyLong(), any());
  }

  @Test
  void moreThanTenDifferentIdsAreRefusedWithoutAskingDrive() {
    List<String> eleven = IntStream.range(0, 11).mapToObj(i -> "file-id-" + (100 + i)).toList();

    assertThat(problem(() -> resolver.resolve(1, 2, List.of(), eleven)))
        .isEqualTo(MealProblem.RECIPE_LIMIT);
    verify(lookup, never()).find(anyLong(), anyLong(), any());
  }

  @Test
  void noPostedIdsMeansNoFiles() {
    assertThat(resolver.resolve(1, 2, List.of(LINKED), null)).isEmpty();
    assertThat(resolver.resolve(1, 2, List.of(LINKED), List.of())).isEmpty();
  }
}
