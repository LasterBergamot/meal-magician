package hu.lasterbergamot.mealmagician.recipes.internal;

import java.util.List;

/**
 * Everything the recipes page and its list fragment need, so the templates take typed data.
 *
 * @param filter the search text and the unlinked switch in force
 * @param owner whether the person owns the household, which decides what the "no folder" state says
 * @param connected whether the household has a recipe folder
 * @param unavailable {@code true} when Drive did not answer and there is no older list to show
 * @param stale {@code true} when the rows come from an older list because Drive did not answer
 * @param textSearchFailed {@code true} when searching inside the files failed and only names were
 *     searched
 * @param truncated {@code true} when the folder is larger than the list can hold
 * @param rows the files to list, in the order to show them
 */
public record RecipesPage(
    RecipeFilter filter,
    boolean owner,
    boolean connected,
    boolean unavailable,
    boolean stale,
    boolean textSearchFailed,
    boolean truncated,
    List<RecipeRow> rows) {

  /**
   * The page of a household with no recipe folder.
   *
   * @param filter the filter of the request
   * @param owner whether the person owns the household
   * @return a page that shows the "connect a folder" state
   */
  static RecipesPage noFolder(RecipeFilter filter, boolean owner) {
    return new RecipesPage(filter, owner, false, false, false, false, false, List.of());
  }

  /**
   * The page for a folder whose file list could not be loaded at all.
   *
   * @param filter the filter of the request
   * @param owner whether the person owns the household
   * @return a page that shows the "Drive does not answer" notice
   */
  static RecipesPage unavailable(RecipeFilter filter, boolean owner) {
    return new RecipesPage(filter, owner, true, true, false, false, false, List.of());
  }

  /**
   * Whether the search box is drawn. It is useless with no folder or no list, and with an empty
   * folder; it stays while a filter has emptied the list, so the person can change the text.
   *
   * @return {@code true} when there are files to search or a filter is set
   */
  public boolean showSearch() {
    return connected && !unavailable && (!rows.isEmpty() || filter.active());
  }

  /**
   * The message key prefix of the empty state to show for an empty row list, or the "no folder"
   * state. The template adds {@code .heading} and {@code .message}.
   *
   * @return the key prefix; for the unlinked switch alone it says that every file is used
   */
  public String emptyKey() {
    if (!connected) {
      return owner ? "recipes.page.empty.nofolder.owner" : "recipes.page.empty.nofolder.member";
    }
    if (!filter.active()) {
      return "recipes.page.empty.nofiles";
    }
    return filter.unlinked() && filter.q().isBlank()
        ? "recipes.page.empty.alllinked"
        : "recipes.page.empty.nomatch";
  }
}
