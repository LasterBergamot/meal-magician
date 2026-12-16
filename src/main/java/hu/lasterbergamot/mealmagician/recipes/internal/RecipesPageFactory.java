package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.recipes.FolderStatus;
import hu.lasterbergamot.mealmagician.recipes.RecipeHit;
import hu.lasterbergamot.mealmagician.recipes.RecipeSearchResult;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Builds the {@link RecipesPage}: asks the recipes module for the files and the catalog for the
 * meals that use them, and joins the two in memory, once per request.
 */
@Component
class RecipesPageFactory {

  /** The most files a search returns; a household's folder is far smaller, typing narrows it. */
  static final int SEARCH_LIMIT = 100;

  private final RecipeService recipes;
  private final MealService meals;

  RecipesPageFactory(RecipeService recipes, MealService meals) {
    this.recipes = recipes;
    this.meals = meals;
  }

  /**
   * Builds the page for one filter. Drive trouble never throws: it turns into a flag on the page,
   * so the person sees a notice (and the last known list when there is one) and never an error
   * page, and an empty list never means "Drive failed".
   *
   * @param userId the signed-in person's id
   * @param householdId the household whose folder and meals are used; nobody else's
   * @param owner whether the person owns the household
   * @param filter the filter from the request
   * @return the page model
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member of the household
   */
  RecipesPage page(long userId, long householdId, boolean owner, RecipeFilter filter) {
    // The status loads the file list once (it is kept for a while), so it also tells whether the
    // list in hand is an out-of-date fallback.
    FolderStatus status = recipes.status(userId, householdId);
    if (!status.connected()) {
      return RecipesPage.noFolder(filter, owner);
    }
    List<RecipeHit> hits;
    boolean textSearchFailed = false;
    try {
      if (filter.q().isBlank()) {
        hits = byName(recipes.list(userId, householdId));
      } else {
        RecipeSearchResult found =
            recipes.search(userId, householdId, filter.q(), null, SEARCH_LIMIT);
        if (found.unavailable()) {
          return RecipesPage.unavailable(filter, owner);
        }
        hits = found.hits();
        textSearchFailed = found.textSearchFailed();
      }
    } catch (RecipesUnavailableException unreachable) {
      return RecipesPage.unavailable(filter, owner);
    }
    Map<String, List<RecipeUse>> uses =
        meals.recipeUse(userId, householdId).stream()
            .collect(Collectors.groupingBy(RecipeUse::fileId));
    List<RecipeRow> rows =
        hits.stream()
            .map(hit -> new RecipeRow(hit, uses.getOrDefault(hit.file().fileId(), List.of())))
            .filter(row -> !filter.unlinked() || !row.linked())
            .toList();
    return new RecipesPage(
        filter,
        owner,
        true,
        false,
        !status.available(),
        textSearchFailed,
        status.truncated(),
        rows);
  }

  /** Files in Hungarian alphabetical order of their names, ignoring the folder they sit in. */
  private static List<RecipeHit> byName(List<RecipeHit> hits) {
    Collator collator = RecipeRanking.collator();
    return hits.stream()
        .sorted(Comparator.comparing((RecipeHit hit) -> hit.file().name(), collator))
        .toList();
  }
}
