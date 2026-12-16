package hu.lasterbergamot.mealmagician.recipes.internal;

import java.util.Map;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * What the recipes page is filtered by: the search text and the "Not linked yet" switch. It is the
 * whole state of the page and lives in the URL ({@code /recipes?q=leves&unlinked=true}), so a
 * reload, Back and a shared link show the same list. It mirrors the meal library's {@code
 * MealFilter}, so the two pages feel alike.
 *
 * @param q the search text; never {@code null}, blank for none
 * @param unlinked whether only files that no meal uses are listed
 */
public record RecipeFilter(String q, boolean unlinked) {

  /** The page's own address, the base of every link. */
  static final String PATH = "/recipes";

  /**
   * Builds a filter from the raw request parameters, tolerating anything a hand-edited URL can
   * hold.
   *
   * @param q the search text, may be {@code null}
   * @param unlinked whether only unlinked files are wanted
   * @return a filter with trimmed text
   */
  public static RecipeFilter of(String q, boolean unlinked) {
    return new RecipeFilter(q == null ? "" : q.strip(), unlinked);
  }

  /**
   * Whether anything narrows the list. An empty list with no filter means an empty folder; an empty
   * list with a filter means "nothing matches".
   *
   * @return {@code true} if there is search text or the unlinked switch is on
   */
  public boolean active() {
    return !q.isBlank() || unlinked;
  }

  /**
   * The address of the page with the unlinked switch set as given and the search text kept.
   *
   * @param newUnlinked whether only unlinked files are shown
   * @return a {@code /recipes?...} address with defaults left out
   */
  public String href(boolean newUnlinked) {
    UriComponentsBuilder url = UriComponentsBuilder.fromPath(PATH);
    if (!q.isBlank()) {
      url.queryParam("q", "{q}");
    }
    if (newUnlinked) {
      url.queryParam("unlinked", "true");
    }
    return url.encode().buildAndExpand(Map.of("q", q)).toUriString();
  }

  /**
   * The address of this very list.
   *
   * @return the same as {@link #href(boolean)} with this filter's own switch
   */
  public String href() {
    return href(unlinked);
  }

  /**
   * The address with the unlinked switch flipped, for the chip.
   *
   * @return the address to fetch
   */
  public String hrefToggleUnlinked() {
    return href(!unlinked);
  }

  /**
   * The address that drops every filter.
   *
   * @return {@code /recipes}
   */
  public String hrefClear() {
    return PATH;
  }
}
