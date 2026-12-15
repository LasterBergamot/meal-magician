package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.recipes.RecipeHit;
import hu.lasterbergamot.mealmagician.recipes.RecipeSearchResult;
import java.util.List;

/**
 * What the recipe picker's list shows: the matching files, then at most one notice row.
 *
 * @param hits the files to list as {@code <li role="option">} rows
 * @param noticeKey the message key of the single notice row under the files, or {@code null} for
 *     none. It says there is no folder, that Drive does not answer, that nothing matched, or that
 *     searching inside the files failed; the more serious reason wins, and a failed Drive is never
 *     shown as "no match"
 */
public record RecipeOptions(List<RecipeHit> hits, String noticeKey) {

  /** Notice: no recipe folder is connected yet. */
  static final String NO_FOLDER = "recipes.options.nofolder";

  /** Notice: Drive did not answer and there is no older list to search. */
  static final String UNAVAILABLE = "recipes.options.unavailable";

  /** Notice: the search ran and nothing matched. */
  static final String NONE = "recipes.options.none";

  /** Notice: only names were searched because the text search failed. */
  static final String TEXT_FAILED = "recipes.options.textfailed";

  /**
   * Builds the list from a search answer.
   *
   * @param result the answer of {@code RecipeService.search}
   * @return the rows and the notice
   */
  static RecipeOptions of(RecipeSearchResult result) {
    String notice = null;
    if (!result.connected()) {
      notice = NO_FOLDER;
    } else if (result.unavailable()) {
      notice = UNAVAILABLE;
    } else if (result.textSearchFailed()) {
      notice = TEXT_FAILED;
    } else if (result.hits().isEmpty()) {
      notice = NONE;
    }
    return new RecipeOptions(result.hits(), notice);
  }
}
