package hu.lasterbergamot.mealmagician.assistant;

import hu.lasterbergamot.mealmagician.recipes.RecipeContent;

/**
 * A recipe file could not be read for the assistant (#231). Nothing was sent to the model. The
 * message holds only the reason's name, never the file's id, name or content.
 */
public class RecipeUnreadableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Why the file was not read. */
  private final RecipeContent.Reason reason;

  /**
   * Creates the exception.
   *
   * @param reason why the file was not read
   */
  public RecipeUnreadableException(RecipeContent.Reason reason) {
    super("the recipe was not read: " + reason);
    this.reason = reason;
  }

  /**
   * Why the file was not read.
   *
   * @return the reason, which decides the message the person sees
   */
  public RecipeContent.Reason reason() {
    return reason;
  }
}
