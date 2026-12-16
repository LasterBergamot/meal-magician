package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException;
import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException.Reason;
import hu.lasterbergamot.mealmagician.catalog.MealDetails;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.planning.OccasionService;
import hu.lasterbergamot.mealmagician.planning.PlanningService;
import hu.lasterbergamot.mealmagician.planning.SlotType;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.recipes.RecipesDisabledException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns a suggested recipe file into a library meal, at the moment a member says yes (#229). The
 * plan and the occasion menus hold meals only, so a recipe needs a meal first; the assistant never
 * makes one by itself.
 *
 * <p>The new meal gets the file's name without its ending and the linked file. Tags, ingredients
 * and notes stay empty, because the assistant has not read the recipe and would be guessing. If a
 * meal uses the file by now, that meal is taken and no second one is made.
 *
 * <p><strong>Two steps, on purpose.</strong> {@link #lookUp} asks Drive and may take seconds, so it
 * runs before any database transaction. {@link #mealFor} only writes, inside the caller's
 * transaction, so a meal is never left behind when the plan refuses the rest.
 */
@Component
public class RecipeMeals {

  private final RecipeService recipes;
  private final MealService meals;
  private final PlanningService planning;
  private final OccasionService occasions;
  private final TransactionTemplate transaction;

  /**
   * Creates the component.
   *
   * @param recipes the recipes module's public service, which knows the household's folder
   * @param meals the catalog's public service
   * @param planning the planner's public service
   * @param occasions the planner's occasion service
   * @param transaction runs the writes of one choice together
   */
  public RecipeMeals(
      RecipeService recipes,
      MealService meals,
      PlanningService planning,
      OccasionService occasions,
      TransactionTemplate transaction) {
    this.recipes = recipes;
    this.meals = meals;
    this.planning = planning;
    this.occasions = occasions;
    this.transaction = transaction;
  }

  /**
   * Looks up the files that still need a meal in the household's own recipe folder. Never call it
   * inside a transaction. Drive is not asked when every file has a meal already.
   *
   * @param userId the {@code app_user} id of the member
   * @param householdId the household
   * @param fileIds the file ids, as stored or posted
   * @return the files that are in the folder, by id; a file that is not is left out
   * @throws RecipeSuggestionException with {@code UNAVAILABLE} if Drive cannot be asked
   */
  Map<String, RecipeFile> lookUp(long userId, long householdId, Collection<String> fileIds) {
    Map<String, RecipeUse> uses = uses(userId, householdId);
    List<String> needed = fileIds.stream().filter(id -> !uses.containsKey(id)).distinct().toList();
    if (needed.isEmpty()) {
      return Map.of();
    }
    try {
      return recipes.find(userId, householdId, needed);
    } catch (RecipesUnavailableException | RecipesDisabledException down) {
      throw new RecipeSuggestionException(Reason.UNAVAILABLE, null);
    }
  }

  /**
   * The library meal of a recipe file: the one that uses it, or a new one. Call it inside the
   * transaction that also uses the meal.
   *
   * @param userId the {@code app_user} id of the member
   * @param householdId the household
   * @param fileId the recipe file
   * @param files what {@link #lookUp} found
   * @param dish the dish's name as the page showed it, for the error; may be {@code null}
   * @return the id of an active library meal
   * @throws RecipeSuggestionException with {@code ARCHIVED} if the file's only meal is archived, or
   *     {@code GONE} if the file is not in the folder
   */
  long mealFor(
      long userId, long householdId, String fileId, Map<String, RecipeFile> files, String dish) {
    RecipeUse use = uses(userId, householdId).get(fileId);
    if (use != null) {
      if (use.archived()) {
        throw new RecipeSuggestionException(Reason.ARCHIVED, use.mealName());
      }
      return use.mealId();
    }
    RecipeFile file = files.get(fileId);
    if (file == null) {
      throw new RecipeSuggestionException(Reason.GONE, dish);
    }
    return meals
        .create(
            userId,
            householdId,
            new MealDetails(
                file.suggestedMealName(), null, List.of(), null, List.of(), List.of(file)))
        .id();
  }

  /**
   * Makes the meal of a suggested recipe and puts it into a slot, both or neither.
   *
   * @param userId the {@code app_user} id of the member who chose it
   * @param householdId the household
   * @param date the day
   * @param slotType the slot type
   * @param fileId the recipe file the member chose
   * @throws RecipeSuggestionException if the recipe cannot be used; nothing was written
   */
  void plan(long userId, long householdId, LocalDate date, SlotType slotType, String fileId) {
    Map<String, RecipeFile> files = lookUp(userId, householdId, List.of(fileId));
    transaction.executeWithoutResult(status ->
        planning.add(
            userId,
            householdId,
            date,
            slotType,
            mealFor(userId, householdId, fileId, files, null),
            null));
  }

  /**
   * Makes the meal of a suggested recipe and adds it to an occasion's menu, both or neither.
   *
   * @param userId the {@code app_user} id of the member who chose it
   * @param householdId the household
   * @param occasionId the occasion, checked before anything else
   * @param fileId the recipe file the member chose
   * @throws hu.lasterbergamot.mealmagician.planning.OccasionNotFoundException if the occasion is
   *     not in this household
   * @throws RecipeSuggestionException if the recipe cannot be used; nothing was written
   */
  void addToMenu(long userId, long householdId, long occasionId, String fileId) {
    occasions.find(userId, householdId, occasionId);
    Map<String, RecipeFile> files = lookUp(userId, householdId, List.of(fileId));
    transaction.executeWithoutResult(status ->
        occasions.addItem(
            userId, householdId, occasionId, mealFor(userId, householdId, fileId, files, null)));
  }

  private Map<String, RecipeUse> uses(long userId, long householdId) {
    return RecipeCodes.byFile(meals.recipeUse(userId, householdId));
  }
}
