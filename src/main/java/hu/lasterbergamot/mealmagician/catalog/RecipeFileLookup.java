package hu.lasterbergamot.mealmagician.catalog;

import java.util.Collection;
import java.util.Map;

/**
 * "Which of these Drive files are really in the household's recipe folder?", asked by the meal form
 * before it links a file to a meal.
 *
 * <p><b>Why an interface in the catalog.</b> Talking to Drive belongs to the {@code recipes}
 * module, and that module needs meals (the catalog), so the catalog cannot call it without a module
 * cycle. The catalog declares what it needs and {@code recipes} provides the bean, the same
 * dependency inversion as {@link RecentMealsProvider}. The catalog treats the bean as optional:
 * with no bean, files already linked still work and a new one is refused with {@link
 * MealProblem#RECIPES_UNAVAILABLE}.
 */
public interface RecipeFileLookup {

  /**
   * Looks the files up in the household's connected folder. The answer is Drive's, so this call is
   * slow and may fail: never call it inside a database transaction.
   *
   * @param userId the {@code app_user} id of the person asking, whose Google access is used
   * @param householdId the household whose connected folder is searched
   * @param fileIds the Drive file ids to look for
   * @return the files that are inside the folder, keyed by file id; an id that is missing from the
   *     folder (or not a file of it) is left out
   * @throws RecipesUnavailableException if Drive cannot be reached or the person's access to it is
   *     gone
   */
  Map<String, RecipeFile> find(long userId, long householdId, Collection<String> fileIds);
}
