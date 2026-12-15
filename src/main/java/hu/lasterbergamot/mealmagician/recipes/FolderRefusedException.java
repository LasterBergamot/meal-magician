package hu.lasterbergamot.mealmagician.recipes;

/**
 * A folder cannot be connected; {@link #problem()} says why, so the page can show the right
 * message. It is an expected outcome of a form, not a server error: the controller turns it into a
 * 422 with the message.
 *
 * <p>The message never contains the link, the folder id or an address.
 */
public class FolderRefusedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final FolderProblem problem;

  /**
   * Creates the exception.
   *
   * @param problem why the folder was refused
   */
  public FolderRefusedException(FolderProblem problem) {
    super("The folder was refused: " + problem);
    this.problem = problem;
  }

  /**
   * Why the folder was refused.
   *
   * @return the reason
   */
  public FolderProblem problem() {
    return problem;
  }
}
