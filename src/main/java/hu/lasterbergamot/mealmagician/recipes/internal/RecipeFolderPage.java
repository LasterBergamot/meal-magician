package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.recipes.FolderProblem;
import hu.lasterbergamot.mealmagician.recipes.FolderStatus;

/**
 * Everything the recipe folder card renders: the folder's status, the time the list was last read
 * (already formatted for the person's language), and, after a refused form, the link they typed and
 * the message key that says why it was refused.
 *
 * <p>The template only calls {@code ctx.t} on the key, so no Hungarian or English text lives in
 * Java. The typed link goes back into the field as it was, so a refused form never loses it.
 *
 * @param status the folder's status, from {@code RecipeService}
 * @param checked when the list was last read, formatted, or {@code null} if it never was
 * @param link the link or id the person typed; {@code ""} when no form was refused
 * @param error the message key of the refusal, or {@code null} when there is none
 */
public record RecipeFolderPage(FolderStatus status, String checked, String link, String error) {

  /**
   * The message key that explains a refused folder. Each reason has its own key, so the owner knows
   * what to do next; for example, a new share can take a few minutes to show up in Drive.
   *
   * @param problem why the folder was refused
   * @return a key of the {@code recipes.folder.error.*} messages
   */
  static String errorKey(FolderProblem problem) {
    return switch (problem) {
      case LINK_INVALID -> "recipes.folder.error.invalid";
      case NOT_SHARED -> "recipes.folder.error.notShared";
      case NOT_A_FOLDER -> "recipes.folder.error.notFolder";
      case NOT_YOURS -> "recipes.folder.error.notYours";
      case TAKEN -> "recipes.folder.error.taken";
      case UNAVAILABLE -> "recipes.folder.error.unavailable";
    };
  }
}
