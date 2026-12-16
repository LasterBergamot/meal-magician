package hu.lasterbergamot.mealmagician.recipes.internal;

/**
 * The answer to a request for a file's content. Drive being unreachable is not one of these: that
 * is a {@link hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException}, as for every
 * other call.
 *
 * @param status whether the content came, or why not
 * @param bytes the content; empty unless the status is {@link Status#OK}
 */
public record DriveContent(Status status, byte[] bytes) {

  /** How a content request ended. */
  public enum Status {
    /** The content is there. */
    OK,
    /** Drive does not have the file or does not show it to the app. */
    MISSING,
    /** The file's owner does not let viewers download it. */
    BLOCKED,
    /** The content is larger than the limit. */
    TOO_LARGE
  }

  /**
   * The content of a file.
   *
   * @param bytes the content
   * @return an answer with the status {@link Status#OK}
   */
  public static DriveContent of(byte[] bytes) {
    return new DriveContent(Status.OK, bytes);
  }

  /**
   * An answer without content.
   *
   * @param status why there is none
   * @return the answer
   */
  public static DriveContent none(Status status) {
    return new DriveContent(status, new byte[0]);
  }

  /** Keeps the content out of logs: says only the status and the size. */
  @Override
  public String toString() {
    return "DriveContent[" + status + ", " + bytes.length + " bytes]";
  }
}
