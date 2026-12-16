package hu.lasterbergamot.mealmagician.catalog;

import java.util.Locale;

/**
 * What a recipe file is, in the few classes a page needs to pick an icon. It is worked out from the
 * file's MIME type, which Drive reports for every file.
 */
public enum RecipeKind {
  /** A Google Doc, a Word file or another text document. */
  DOCUMENT,
  /** A Google Sheet or an Excel file. */
  SPREADSHEET,
  /** A PDF. */
  PDF,
  /** A photo or other picture. */
  IMAGE,
  /** Anything else, shown with a generic file icon. */
  OTHER;

  /**
   * Classifies a MIME type.
   *
   * @param mimeType the type Drive reported, for example {@code application/pdf}; may be {@code
   *     null}
   * @return the kind, {@link #OTHER} when the type is {@code null} or not recognised
   */
  public static RecipeKind of(String mimeType) {
    if (mimeType == null) {
      return OTHER;
    }
    String type = mimeType.strip().toLowerCase(Locale.ROOT);
    if (type.startsWith("image/")) {
      return IMAGE;
    }
    return switch (type) {
      case "application/pdf" -> PDF;
      case "application/vnd.google-apps.document",
          "application/msword",
          "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
          "application/vnd.oasis.opendocument.text",
          "application/rtf",
          "text/plain" ->
          DOCUMENT;
      case "application/vnd.google-apps.spreadsheet",
          "application/vnd.ms-excel",
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
          "application/vnd.oasis.opendocument.spreadsheet",
          "text/csv" ->
          SPREADSHEET;
      default -> OTHER;
    };
  }
}
