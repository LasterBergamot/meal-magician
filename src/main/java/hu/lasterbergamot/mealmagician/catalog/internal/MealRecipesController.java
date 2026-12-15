package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.catalog.InvalidMealException;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.MealView;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.shared.web.RecipesSwitchSource;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The recipe card of the meal page: link a file to a meal at once ("Add recipe") and unlink one
 * (behind a confirm). Both answer with {@code meal/_recipes}, the card's content, which htmx swaps
 * in place; there is no full page.
 *
 * <p>The browser posts a Drive file id only. {@link RecipeResolver} checks that the file is in the
 * household's recipe folder and supplies its name and type, <em>before</em> the meal service starts
 * its transaction, because a new file costs a call to Drive. A refused file answers {@code 422} and
 * a change that raced with another one {@code 409}, both with the card and a message, so the list
 * stays on screen. While the recipes feature is off both routes answer {@code 404}, as if they did
 * not exist. Like the rest of the library they are open to every member and scoped to the {@link
 * CurrentHousehold}.
 */
@Controller
@RequestMapping("/meals/{mealId}/recipes")
class MealRecipesController {

  private static final String CARD = "meal/_recipes";

  private final MealService meals;
  private final RecipeResolver resolver;
  private final ObjectProvider<RecipesSwitchSource> recipesSwitch;

  MealRecipesController(
      MealService meals,
      RecipeResolver resolver,
      ObjectProvider<RecipesSwitchSource> recipesSwitch) {
    this.meals = meals;
    this.resolver = resolver;
    this.recipesSwitch = recipesSwitch;
  }

  /**
   * Links one recipe file to the meal.
   *
   * @param user the signed-in person, whose Google access the file lookup uses
   * @param household the household of the request
   * @param mealId the meal
   * @param file the Drive file id the person chose
   * @param response the response, which gets the status of a refusal
   * @param model receives the meal and, when something went wrong, the message key
   * @return the recipe card; with {@code 422} when the file is not in the folder, Drive does not
   *     answer or the meal already has 10 files, and with {@code 409} when someone else changed the
   *     meal at the same moment
   * @throws hu.lasterbergamot.mealmagician.catalog.MealNotFoundException (404) if the meal does not
   *     exist in this household, whatever was sent
   * @throws ResponseStatusException (404) while the recipes feature is off
   */
  @PostMapping
  String add(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @PathVariable long mealId,
      @RequestParam(defaultValue = "") String file,
      HttpServletResponse response,
      Model model) {
    requireOn();
    MealView meal = meals.find(user.userId(), household.id(), mealId);
    try {
      List<RecipeFile> found =
          resolver.resolve(user.userId(), household.id(), meal.recipes(), List.of(file));
      return card(model, meals.addRecipe(user.userId(), household.id(), mealId, found.get(0)));
    } catch (InvalidMealException refused) {
      response.setStatus(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
      String errorKey = MealFormPage.rejected(MealForm.blank(), refused).error("recipes");
      return card(model, meal, errorKey, false);
    } catch (OptimisticLockingFailureException clash) {
      return conflict(response, model, user, household, mealId);
    }
  }

  /**
   * Unlinks one recipe file from the meal. The file in Drive is not touched. A file the meal does
   * not carry (someone else removed it first) changes nothing and the list is shown as it is.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param mealId the meal
   * @param fileId the Drive file id to unlink
   * @param response the response, which gets {@code 409} on a clash
   * @param model receives the meal
   * @return the recipe card, with {@code 409} when someone else changed the meal at the same moment
   * @throws hu.lasterbergamot.mealmagician.catalog.MealNotFoundException (404) if the meal does not
   *     exist in this household
   * @throws ResponseStatusException (404) while the recipes feature is off
   */
  @PostMapping("/{fileId}/remove")
  String remove(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @PathVariable long mealId,
      @PathVariable String fileId,
      HttpServletResponse response,
      Model model) {
    requireOn();
    try {
      return card(model, meals.removeRecipe(user.userId(), household.id(), mealId, fileId));
    } catch (OptimisticLockingFailureException clash) {
      return conflict(response, model, user, household, mealId);
    }
  }

  private void requireOn() {
    RecipesSwitchSource source = recipesSwitch.getIfAvailable();
    if (source == null || !source.enabled()) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
  }

  private static String card(Model model, MealView meal) {
    return card(model, meal, null, false);
  }

  private static String card(Model model, MealView meal, String errorKey, boolean conflict) {
    model.addAttribute("meal", meal);
    model.addAttribute("errorKey", errorKey);
    model.addAttribute("conflict", conflict);
    return CARD;
  }

  /** The card as it is stored now, with the "someone else changed this meal" warning and a 409. */
  private String conflict(
      HttpServletResponse response,
      Model model,
      SignedInUser user,
      CurrentHousehold household,
      long mealId) {
    response.setStatus(HttpServletResponse.SC_CONFLICT);
    return card(model, meals.find(user.userId(), household.id(), mealId), null, true);
  }
}
