package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.catalog.InvalidMealException;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.OccasionType;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.shared.web.Htmx;
import hu.lasterbergamot.mealmagician.shared.web.RecipesSwitchSource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The create and edit form of a meal: name, notes, recipe link, tags, ingredients, recipe files and
 * occasion types.
 *
 * <p>A rejected form answers {@code 422} (or {@code 409} when someone else saved the meal while the
 * form was open) with the form fragment for htmx, or the whole page otherwise, and keeps what was
 * typed. A saved form ends with {@link Htmx#redirect}. Like the rest of the library it is open to
 * every member and scoped to the {@link CurrentHousehold}.
 *
 * <p><b>Recipe files.</b> While the recipes feature is on, the form posts the files' Drive ids (the
 * repeated {@code recipes} parameter) and {@link RecipeResolver} turns them into files
 * <em>before</em> the meal service starts its transaction, because new ids need a call to Drive.
 * Files the meal already carries are taken from the meal, so saving works while Drive is down.
 * While the feature is off the form has no such field and the meal's files are left alone.
 */
@Controller
@RequestMapping("/meals")
class MealFormController {

  private static final String FRAGMENT = "meal/_form";
  private static final String PAGE = "meal/form";

  /** The name of the repeated request parameter and hidden input that carries one chip each. */
  private static final String INGREDIENTS = "ingredients";

  /** The name of the repeated request parameter and hidden input that carries one file id each. */
  private static final String RECIPES = "recipes";

  private final MealService meals;
  private final RecipeResolver resolver;
  private final ObjectProvider<RecipesSwitchSource> recipesSwitch;

  MealFormController(
      MealService meals,
      RecipeResolver resolver,
      ObjectProvider<RecipesSwitchSource> recipesSwitch) {
    this.meals = meals;
    this.resolver = resolver;
    this.recipesSwitch = recipesSwitch;
  }

  /**
   * Shows the empty form for a new meal, or, with {@code recipe}, the form for a recipe file that
   * has no meal yet: the file is linked and the name is taken from it.
   *
   * @param user the signed-in person, whose Google access the file lookup uses
   * @param household the household of the request (the page is household data's gateway, so the
   *     person must have one)
   * @param recipe the Drive file id to start from; ignored while the recipes feature is off, and an
   *     id that is not in the household's recipe folder (or a Drive that does not answer) gives the
   *     empty form, never an error
   * @param request the current request
   * @param response the response, which receives {@code Vary: HX-Request}
   * @param model receives the form model
   * @return the form page, or only the form for htmx
   */
  @GetMapping("/new")
  String blank(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam(required = false) String recipe,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    MealForm form = MealForm.blank();
    if (recipe != null && recipesOn()) {
      try {
        form =
            MealForm.forRecipe(
                resolver.resolve(user.userId(), household.id(), List.of(), List.of(recipe)).get(0));
      } catch (InvalidMealException unknownFile) {
        // An unknown or unreachable file is no reason to refuse the page: start from nothing.
      }
    }
    model.addAttribute("page", MealFormPage.of(form));
    return Htmx.view(request, response, FRAGMENT, PAGE);
  }

  /**
   * Adds a meal with all its details.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param name the typed name
   * @param notes the typed notes
   * @param recipeUrl the typed recipe link
   * @param tags the typed tags, separated by commas
   * @param occasion the ticked occasion types
   * @param request the current request, whose repeated {@code ingredients} parameter holds the
   *     picker's chips
   * @param response the response
   * @param model receives the form model when a field is rejected
   * @return a redirect to the list, or the form with {@code 422} and the message under the field
   */
  @PostMapping
  String create(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam(defaultValue = "") String name,
      @RequestParam(defaultValue = "") String notes,
      @RequestParam(defaultValue = "") String recipeUrl,
      @RequestParam(defaultValue = "") String tags,
      @RequestParam(required = false) List<OccasionType> occasion,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    MealForm form =
        new MealForm(
            null,
            0,
            name,
            notes,
            recipeUrl,
            tags,
            types(occasion),
            MealForm.namesOf(request.getParameterValues(INGREDIENTS)),
            pending(request, List.of()));
    try {
      form = resolved(form, user, household, List.of());
      meals.create(user.userId(), household.id(), form.details());
      return Htmx.redirect(request, response, "/meals");
    } catch (InvalidMealException refused) {
      response.setStatus(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
      model.addAttribute("page", MealFormPage.rejected(form, refused));
      return Htmx.view(request, response, FRAGMENT, PAGE);
    }
  }

  /**
   * Shows the form filled with a stored meal.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param mealId the meal to edit
   * @param request the current request
   * @param response the response, which receives {@code Vary: HX-Request}
   * @param model receives the form model
   * @return the form page, or only the form for htmx
   * @throws hu.lasterbergamot.mealmagician.catalog.MealNotFoundException (404) if the meal does not
   *     exist in this household
   */
  @GetMapping("/{mealId}/edit")
  String edit(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @PathVariable long mealId,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    MealForm form = MealForm.of(meals.find(user.userId(), household.id(), mealId));
    model.addAttribute("page", MealFormPage.of(form));
    return Htmx.view(request, response, FRAGMENT, PAGE);
  }

  /**
   * Saves the changes to a meal.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param mealId the meal to change
   * @param version the version the form was opened with
   * @param name the typed name
   * @param notes the typed notes
   * @param recipeUrl the typed recipe link
   * @param tags the typed tags, separated by commas
   * @param occasion the ticked occasion types
   * @param request the current request, whose repeated {@code ingredients} parameter holds the
   *     picker's chips
   * @param response the response
   * @param model receives the form model when the change is rejected
   * @return a redirect to the meal's page, or the form with {@code 422} (a field is wrong) or
   *     {@code 409} (someone else saved first)
   * @throws hu.lasterbergamot.mealmagician.catalog.MealNotFoundException (404) if the meal does not
   *     exist in this household, whatever was typed
   */
  @PostMapping("/{mealId}")
  String update(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @PathVariable long mealId,
      @RequestParam(defaultValue = "0") long version,
      @RequestParam(defaultValue = "") String name,
      @RequestParam(defaultValue = "") String notes,
      @RequestParam(defaultValue = "") String recipeUrl,
      @RequestParam(defaultValue = "") String tags,
      @RequestParam(required = false) List<OccasionType> occasion,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model) {
    List<RecipeFile> current =
        recipesOn() ? meals.find(user.userId(), household.id(), mealId).recipes() : List.of();
    MealForm form =
        new MealForm(
            mealId,
            version,
            name,
            notes,
            recipeUrl,
            tags,
            types(occasion),
            MealForm.namesOf(request.getParameterValues(INGREDIENTS)),
            pending(request, current));
    try {
      form = resolved(form, user, household, current);
      meals.edit(user.userId(), household.id(), mealId, form.details(), version);
      return Htmx.redirect(request, response, "/meals/" + mealId);
    } catch (InvalidMealException refused) {
      response.setStatus(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
      model.addAttribute("page", MealFormPage.rejected(form, refused));
    } catch (OptimisticLockingFailureException stale) {
      response.setStatus(HttpServletResponse.SC_CONFLICT);
      model.addAttribute("page", MealFormPage.stale(form));
    }
    return Htmx.view(request, response, FRAGMENT, PAGE);
  }

  private boolean recipesOn() {
    RecipesSwitchSource source = recipesSwitch.getIfAvailable();
    return source != null && source.enabled();
  }

  /**
   * The recipe files as the form posted them, before Drive is asked: a file the meal already
   * carries keeps its name, any other id gets no name yet (it is drawn as an "unknown file" if the
   * save is refused before the id can be resolved). {@code null} while the recipes feature is off.
   */
  private List<RecipeFile> pending(HttpServletRequest request, List<RecipeFile> current) {
    if (!recipesOn()) {
      return null;
    }
    return new LinkedHashSet<>(MealForm.namesOf(request.getParameterValues(RECIPES)))
        .stream()
            .map(id ->
                current.stream()
                    .filter(file -> file.fileId().equals(id))
                    .findFirst()
                    .orElse(new RecipeFile(id, null, null)))
            .toList();
  }

  /**
   * Turns the posted ids into files with names, outside any transaction (a new id costs a call to
   * Drive). Files the meal already carries come from {@code current}, so Drive is not asked for
   * them.
   *
   * @throws InvalidMealException if an id is unknown, the limit is exceeded or Drive does not
   *     answer for a new file
   */
  private MealForm resolved(
      MealForm form, SignedInUser user, CurrentHousehold household, List<RecipeFile> current) {
    if (form.recipes() == null) {
      return form;
    }
    List<String> ids = form.recipes().stream().map(RecipeFile::fileId).toList();
    return form.withRecipes(resolver.resolve(user.userId(), household.id(), current, ids));
  }

  private static Set<OccasionType> types(List<OccasionType> ticked) {
    EnumSet<OccasionType> types = EnumSet.noneOf(OccasionType.class);
    if (ticked != null) {
      types.addAll(ticked);
    }
    return types;
  }
}
