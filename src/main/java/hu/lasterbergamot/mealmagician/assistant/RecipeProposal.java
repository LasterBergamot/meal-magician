package hu.lasterbergamot.mealmagician.assistant;

import java.util.List;

/**
 * What the assistant found in one recipe file (#231), for the person to check in the meal form.
 * Nothing of it is saved until they save the form.
 *
 * @param recipeName the name of the file it was read from, as Drive shows it
 * @param ingredients the main ingredients, most important first; may be empty
 * @param tags a few tags, the household's own spelling where one fits; may be empty
 */
public record RecipeProposal(String recipeName, List<String> ingredients, List<String> tags) {

  /**
   * Whether nothing usable was found, for example because the file is not a recipe.
   *
   * @return {@code true} when there is neither an ingredient nor a tag
   */
  public boolean isEmpty() {
    return ingredients.isEmpty() && tags.isEmpty();
  }
}
