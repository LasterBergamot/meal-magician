package hu.lasterbergamot.mealmagician.assistant;

/**
 * A recipe the assistant suggested cannot become a meal right now (#229). Nothing was written. The
 * page shows why, so the member can take the suggestion out, restore the meal or try again later.
 *
 * <p>The exception's message holds only the reason. The dish's name comes from a file name, which
 * is never logged, so it is available separately for the page.
 */
public class RecipeSuggestionException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Why the recipe cannot be used. */
  public enum Reason {
    /** Google Drive could not be asked, or the recipes feature was switched off meanwhile. */
    UNAVAILABLE,
    /** The file is not in the household's recipe folder (any more). */
    GONE,
    /** The file's meal is archived; it is never restored without the member asking for it. */
    ARCHIVED
  }

  private final Reason reason;
  private final String dish;

  /**
   * Creates the exception.
   *
   * @param reason why the recipe cannot be used
   * @param dish the dish's name for the page; {@code null} when the reason is about no single dish
   */
  public RecipeSuggestionException(Reason reason, String dish) {
    super("The suggested recipe cannot be used: " + reason);
    this.reason = reason;
    this.dish = dish;
  }

  /**
   * Why the recipe cannot be used.
   *
   * @return the reason
   */
  public Reason reason() {
    return reason;
  }

  /**
   * The dish it is about, for the page only; never log it.
   *
   * @return the name, or {@code null}
   */
  public String dish() {
    return dish;
  }
}
