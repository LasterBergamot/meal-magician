package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The list behind the recipe picker on the meal form: {@code GET /recipes/options?q=&name=} returns
 * the household's matching recipe files as {@code <li role="option">} rows for htmx to put into a
 * combobox's listbox, followed by one notice row when there is nothing to pick.
 *
 * <p>It answers with a fragment only, never a page. Like the rest of the module it is open to every
 * member and scoped to the {@link CurrentHousehold}, so another household's files are never listed
 * and a person in no household gets a 404. While the module is off the gate answers 204 before this
 * class is reached.
 */
@Controller
@RequestMapping("/recipes/options")
class RecipeOptionsController {

  /** The most rows the list shows; a phone screen holds fewer, and typing narrows it anyway. */
  static final int LIMIT = 20;

  private static final String FRAGMENT = "recipes/_options";

  private final RecipeService recipes;

  RecipeOptionsController(RecipeService recipes) {
    this.recipes = recipes;
  }

  /**
   * Lists the files that match the typed text.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param q the text typed so far; blank suggests files that look like the meal's name
   * @param name the name of the meal being edited, used only when {@code q} is blank
   * @param model receives the {@link RecipeOptions}
   * @return the options fragment
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException (404) if the person
   *     is not a member of the household
   */
  @GetMapping
  String options(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String name,
      Model model) {
    model.addAttribute(
        "options", RecipeOptions.of(recipes.search(user.userId(), household.id(), q, name, LIMIT)));
    return FRAGMENT;
  }
}
