package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeKind;
import hu.lasterbergamot.mealmagician.shared.web.IconName;

/**
 * Picks the icon that stands for a recipe file's kind on the meal page. The choice lives here and
 * not in the template because the template guard ({@code UiGuardTest}) reads a Java block in a
 * template as literal text, and because a test can then check every kind has an icon.
 */
public final class RecipeIcons {

  private RecipeIcons() {}

  /**
   * The icon for a kind of recipe file.
   *
   * @param kind what the file is, worked out from its MIME type
   * @return a picture for images, a table for spreadsheets, a text page for documents and PDFs, and
   *     the book for anything else
   */
  public static IconName of(RecipeKind kind) {
    return switch (kind) {
      case IMAGE -> IconName.IMAGE;
      case SPREADSHEET -> IconName.TABLE;
      case DOCUMENT, PDF -> IconName.FILE_TEXT;
      case OTHER -> IconName.BOOK;
    };
  }
}
