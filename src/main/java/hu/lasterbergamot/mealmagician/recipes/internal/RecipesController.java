package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.shared.web.Htmx;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The recipes page: the files of the household's connected Drive folder, with the meals that use
 * them, searchable and filterable to the files no meal uses yet. It is reached from the Meals |
 * Recipes switch at the top of the Meals page; it is not a navigation destination of its own.
 *
 * <p>Like the rest of the module it is open to every member and scoped to the {@link
 * CurrentHousehold}, so another household's folder and meals are never shown and a person in no
 * household gets a 404. While the module is off the gate answers 404 before this class is reached.
 * The URL serves the whole page and, for htmx, just the list, so typing swaps only the list.
 */
@Controller
@RequestMapping("/recipes")
class RecipesController {

  private final RecipesPageFactory pages;

  RecipesController(RecipesPageFactory pages) {
    this.pages = pages;
  }

  /**
   * Shows the recipe files, filtered by the query parameters.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param q the text to search for, in file names and inside the files; blank lists everything
   * @param unlinked {@code true} to list only files that no meal uses
   * @param request the current request
   * @param response the response, which receives {@code Vary: HX-Request}
   * @param model receives the {@link RecipesPage}
   * @return the whole page, or only the list for htmx
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException (404) if the person
   *     is not a member of the household
   */
  @GetMapping
  String list(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "false") boolean unlinked,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    model.addAttribute(
        "page",
        pages.page(
            user.userId(), household.id(), household.isOwner(), RecipeFilter.of(q, unlinked)));
    return Htmx.view(request, response, "recipes/_list", "recipes/page");
  }
}
