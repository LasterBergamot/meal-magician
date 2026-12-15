package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import hu.lasterbergamot.mealmagician.recipes.RecipeHit;
import hu.lasterbergamot.mealmagician.shared.web.IconName;
import java.util.List;

/**
 * One file on the recipes page: what Drive lists, joined with the meals that use it. The join is
 * done here, in memory, because the file list belongs to this module and the links to {@code
 * catalog}; neither may read the other's tables.
 *
 * @param hit the file, its folder path and whether it was found by its text
 * @param uses the meals that carry the file, archived ones included; empty for an unlinked file
 */
public record RecipeRow(RecipeHit hit, List<RecipeUse> uses) {

  /**
   * The file itself, for the name, the Drive link and the "make a meal" address.
   *
   * @return the file of the hit
   */
  public RecipeFile file() {
    return hit.file();
  }

  /**
   * Whether any meal uses the file. A file used only by an archived meal counts as linked: the link
   * is still there, and the person can restore the meal.
   *
   * @return {@code true} when at least one meal carries the file
   */
  public boolean linked() {
    return !uses.isEmpty();
  }

  /**
   * The icon for the kind of file, so a photo, a table and a text look different at a glance.
   *
   * @return the icon; the book for a file of an unknown kind
   */
  public IconName icon() {
    return switch (file().kind()) {
      case DOCUMENT, PDF -> IconName.FILE_TEXT;
      case SPREADSHEET -> IconName.TABLE;
      case IMAGE -> IconName.IMAGE;
      case OTHER -> IconName.BOOK;
    };
  }

  /**
   * The address of the new-meal form with this file linked and the name filled in. The id is
   * checked on the way in, so only a valid Drive id ever reaches the address.
   *
   * @return {@code /meals/new?recipe=<id>}
   */
  public String makeMealHref() {
    return "/meals/new?recipe=" + file().fileId();
  }
}
