package hu.lasterbergamot.mealmagician.recipes;

/**
 * What {@link RecipeService#read} found in one recipe file (#231): its text, the file itself, or
 * the reason it cannot be read. The reasons are results and not exceptions, because each needs its
 * own message for the person.
 *
 * <p>A content is used for one request and then forgotten: never store it, log it or put it into an
 * exception message.
 */
public sealed interface RecipeContent {

  /**
   * The text of a Google Doc or a Word file.
   *
   * @param text the plain text, never blank
   */
  record Text(String text) implements RecipeContent {

    /** Keeps the recipe out of logs: says only how long the text is. */
    @Override
    public String toString() {
      return "Text[" + text.length() + " characters]";
    }
  }

  /**
   * A PDF or a photo, unchanged.
   *
   * @param bytes the file; not copied, so treat it as read-only
   * @param mimeType {@code application/pdf}, {@code image/jpeg} or {@code image/png}
   */
  record Binary(byte[] bytes, String mimeType) implements RecipeContent {

    /** Keeps the recipe out of logs: says only the type and the size. */
    @Override
    public String toString() {
      return "Binary[" + mimeType + ", " + bytes.length + " bytes]";
    }
  }

  /**
   * The file was not read.
   *
   * @param reason why
   */
  record Unreadable(Reason reason) implements RecipeContent {}

  /** Why a file was not read. */
  enum Reason {
    /** It is not in the household's connected folder, or Drive does not have it any more. */
    MISSING,
    /** Its type is none of those the app can read. */
    UNSUPPORTED,
    /** It is larger than the app reads. */
    TOO_LARGE,
    /** Its owner switched off downloading for viewers. */
    BLOCKED,
    /** It is empty, damaged or built in a way the app refuses to open. */
    DAMAGED,
    /** Drive did not answer; trying again may help. */
    UNAVAILABLE
  }
}
