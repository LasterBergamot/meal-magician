package hu.lasterbergamot.mealmagician.catalog;

/**
 * Google Drive could not be asked: it is unreachable, or the person's access to it has expired.
 * Thrown by a {@link RecipeFileLookup}. The meal form turns it into {@link
 * MealProblem#RECIPES_UNAVAILABLE} ("try again later") instead of a server error, and keeps the
 * files already linked.
 *
 * <p>The message must never contain a file id or a file name: they are household data.
 */
public class RecipesUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param message what went wrong, without any file id or name
   * @param cause the underlying failure, or {@code null}
   */
  public RecipesUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
