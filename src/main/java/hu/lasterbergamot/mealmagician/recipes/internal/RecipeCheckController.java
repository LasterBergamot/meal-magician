package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.recipes.FileState;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The check of a meal page's recipe files: {@code GET /recipes/check?meal=<id>}, loaded by htmx
 * <em>after</em> the page is on screen, so a slow Drive never delays the page.
 *
 * <p>The answer is only out-of-band swaps ({@code recipes/_check}): a "not found in the folder"
 * badge for each file that really is gone, and a quiet note when some file could not be checked. A
 * file is flagged only when {@link RecipeService#check} is sure ({@link FileState#MISSING}); a
 * Drive that does not answer flags nothing. The meal must belong to the current household (another
 * household's meal is a 404), and while the module is off the gate answers 204 before this class is
 * reached.
 */
@Controller
@RequestMapping("/recipes/check")
class RecipeCheckController {

  private final RecipeService recipes;
  private final MealService meals;

  RecipeCheckController(RecipeService recipes, MealService meals) {
    this.recipes = recipes;
    this.meals = meals;
  }

  /**
   * Checks the files linked to one meal.
   *
   * @param user the signed-in person, whose membership is checked
   * @param household the household of the request
   * @param meal the meal whose files are checked
   * @param model receives the ids of the missing files and whether some file was not checkable
   * @return the out-of-band fragment; empty when every file is in the folder
   * @throws hu.lasterbergamot.mealmagician.catalog.MealNotFoundException (404) if the meal does not
   *     exist in this household
   */
  @GetMapping
  String check(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam long meal,
      Model model) {
    List<String> ids =
        meals.find(user.userId(), household.id(), meal).recipes().stream()
            .map(RecipeFile::fileId)
            .toList();
    Map<String, FileState> states = recipes.check(user.userId(), household.id(), ids);
    model.addAttribute("missing", ids(states, FileState.MISSING));
    model.addAttribute("unchecked", !ids(states, FileState.UNKNOWN).isEmpty());
    return "recipes/_check";
  }

  private static List<String> ids(Map<String, FileState> states, FileState wanted) {
    return states.entrySet().stream()
        .filter(entry -> entry.getValue() == wanted)
        .map(Map.Entry::getKey)
        .toList();
  }
}
