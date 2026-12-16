package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.AssistantService;
import hu.lasterbergamot.mealmagician.assistant.DraftGenerationException;
import hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException;
import hu.lasterbergamot.mealmagician.assistant.RecipeUnreadableException;
import hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException;
import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.recipes.RecipeContent;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * "Fill in from the recipe" on the meal form (#231). The form belongs to the catalog, which must
 * not depend on the assistant, so it only has an empty place that loads {@code /entry}; the rest is
 * here. Nothing is saved: the answer puts proposals into the form's own fields, in the browser.
 */
@Controller
@RequestMapping("/assistant/recipes")
class AssistantRecipeController {

  private static final String VIEW = "assistant/_recipe_fill";

  private final AssistantService assistant;
  private final RecipeService recipes;

  /**
   * Creates the controller.
   *
   * @param assistant the assistant's public service
   * @param recipes says whether the recipes feature is on
   */
  AssistantRecipeController(AssistantService assistant, RecipeService recipes) {
    this.assistant = assistant;
    this.recipes = recipes;
  }

  /**
   * The button, loaded by the meal form.
   *
   * @param household the household of the request; only a member gets here
   * @param response the response, {@code 204} while the recipes feature is off
   * @param model receives the page part
   * @return the button, or nothing ({@code 204} also while the assistant is off)
   */
  @GetMapping("/entry")
  String entry(CurrentHousehold household, HttpServletResponse response, Model model) {
    if (!recipes.enabled()) {
      response.setStatus(HttpStatus.NO_CONTENT.value());
      return null;
    }
    model.addAttribute("page", RecipeFillPage.button());
    return VIEW;
  }

  /**
   * Reads a linked recipe, or asks which one when the form has several.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param linked the recipe files in the form, saved or not
   * @param fileId the file chosen among several; empty when none was chosen yet
   * @param response the response, which gets the error status when nothing was read
   * @param model receives the page part
   * @return the button with the proposal, the choice or the reason under it; only the button when
   *     no file was sent
   */
  @PostMapping("/read")
  String read(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam(name = "recipes", defaultValue = "") List<String> linked,
      @RequestParam(name = "file", defaultValue = "") String fileId,
      HttpServletResponse response,
      Model model) {
    RecipeFillPage page;
    try {
      if (fileId.isEmpty() && linked.isEmpty()) {
        page = RecipeFillPage.button();
      } else if (fileId.isEmpty() && linked.size() > 1) {
        page =
            RecipeFillPage.choose(assistant.linkedRecipes(user.userId(), household.id(), linked));
      } else {
        String chosen = fileId.isEmpty() ? linked.getFirst() : fileId;
        page =
            RecipeFillPage.found(
                assistant.readRecipe(
                    user.userId(), household.id(), LocaleContextHolder.getLocale(), chosen));
      }
    } catch (RecipeUnreadableException unreadable) {
      response.setStatus(
          unreadable.reason() == RecipeContent.Reason.MISSING
              ? HttpStatus.NOT_FOUND.value()
              : HttpStatus.UNPROCESSABLE_CONTENT.value());
      page = RecipeFillPage.refused(ErrorNotice.unreadable(unreadable.reason()));
    } catch (SpendCapExceededException cap) {
      response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
      page = RecipeFillPage.refused(ErrorNotice.cap());
    } catch (ModelUnavailableException | DraftGenerationException unavailable) {
      response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
      page =
          RecipeFillPage.refused(new ErrorNotice("danger", "assistant.error.unavailable", false));
    }
    model.addAttribute("page", page);
    return VIEW;
  }
}
