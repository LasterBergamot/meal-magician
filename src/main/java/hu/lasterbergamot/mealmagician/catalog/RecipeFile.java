package hu.lasterbergamot.mealmagician.catalog;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One recipe file in the household's connected Google Drive folder, as the pages and the assistant
 * see it. The meal stores a copy of the name and type so a meal page needs no call to Drive; the
 * {@code recipes} module refreshes the name from time to time.
 *
 * <p>The link to the file is never stored or accepted from a browser: {@link #href()} builds it
 * from the id, so a page can only ever link to {@code drive.google.com}.
 *
 * @param fileId the Drive file id; only ids that pass {@link #isValidId} are stored
 * @param name the file name as Drive shows it
 * @param mimeType the MIME type Drive reported
 */
public record RecipeFile(String fileId, String name, String mimeType) {

  /**
   * The start of every link to a Drive file. The one place the format lives, so if the trial in
   * #197 shows that another form works better, the change is a one-line edit here.
   */
  public static final String LINK_BASE = "https://drive.google.com/open?id=";

  /** The most recipe files one meal can carry. */
  public static final int MAX_PER_MEAL = 10;

  /**
   * The longest meal name {@link #suggestedMealName} may return (the same as a meal's own limit).
   */
  private static final int SUGGESTED_NAME_MAX = 200;

  /** What a Drive file id looks like: letters, digits, {@code _} and {@code -}, 10 to 128 long. */
  private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{10,128}");

  /** The file extensions {@link #suggestedMealName} strips; anything else is part of the name. */
  private static final Set<String> KNOWN_EXTENSIONS =
      Set.of(
          "pdf", "doc", "docx", "odt", "rtf", "txt", "xls", "xlsx", "ods", "csv", "jpg", "jpeg",
          "png", "gif", "webp", "heic", "heif");

  /**
   * Tells whether a text can be a Drive file id. The check keeps odd characters (quotes, slashes,
   * blanks) out of the database and out of the Drive query the {@code recipes} module builds.
   *
   * @param id the text to check, may be {@code null}
   * @return {@code true} for 10 to 128 letters, digits, {@code _} or {@code -}
   */
  public static boolean isValidId(String id) {
    return id != null && ID.matcher(id).matches();
  }

  /**
   * The link that opens the file in Drive, built by the server from the id.
   *
   * @return {@link #LINK_BASE} followed by the file id
   */
  public String href() {
    return LINK_BASE + fileId;
  }

  /**
   * What kind of file this is, for choosing an icon.
   *
   * @return the kind worked out from the MIME type
   */
  public RecipeKind kind() {
    return RecipeKind.of(mimeType);
  }

  /**
   * A meal name to offer when a meal is made from this file: the file name without a known
   * extension, with underscores turned into spaces and runs of blanks collapsed, cut to 200
   * characters. {@code nagyi_sutije.jpg} gives {@code nagyi sutije}; {@code 1.5 l leves.pdf} keeps
   * its dot as part of the name and only loses {@code .pdf}.
   *
   * @return the suggested name; empty if the file name has nothing else
   */
  public String suggestedMealName() {
    String base = name == null ? "" : name;
    int dot = base.lastIndexOf('.');
    if (dot >= 0 && KNOWN_EXTENSIONS.contains(base.substring(dot + 1).toLowerCase(Locale.ROOT))) {
      base = base.substring(0, dot);
    }
    String cleaned = base.replace('_', ' ').replaceAll("\\s+", " ").strip();
    if (cleaned.length() > SUGGESTED_NAME_MAX) {
      cleaned = cleaned.substring(0, SUGGESTED_NAME_MAX).strip();
    }
    return cleaned;
  }
}
