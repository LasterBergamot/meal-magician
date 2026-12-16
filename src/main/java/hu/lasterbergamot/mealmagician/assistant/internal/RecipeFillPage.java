package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.RecipeProposal;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import java.util.List;

/**
 * The "Fill in from the recipe" part of the meal form (#231): always the button, and under it at
 * most one of the three.
 *
 * @param choices the linked files to choose from; empty unless the form has several
 * @param proposal what was read, or {@code null}
 * @param notice why nothing was read, or {@code null}
 */
public record RecipeFillPage(
    List<RecipeFile> choices, RecipeProposal proposal, ErrorNotice notice) {

  static RecipeFillPage button() {
    return new RecipeFillPage(List.of(), null, null);
  }

  static RecipeFillPage choose(List<RecipeFile> choices) {
    return new RecipeFillPage(choices, null, null);
  }

  static RecipeFillPage found(RecipeProposal proposal) {
    return new RecipeFillPage(List.of(), proposal, null);
  }

  static RecipeFillPage refused(ErrorNotice notice) {
    return new RecipeFillPage(List.of(), null, notice);
  }
}
