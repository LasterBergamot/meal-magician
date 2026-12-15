package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.catalog.InvalidMealException;
import hu.lasterbergamot.mealmagician.catalog.MealProblem;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeFileLookup;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Turns the file ids a meal form posted into {@link RecipeFile} values that are safe to store: it
 * is the step between the controller and {@code MealService}.
 *
 * <p>A browser only ever sends ids, never names, types or links, so a person cannot attach a file
 * from outside the household's recipe folder or invent a name. Ids that are already linked to the
 * meal are taken from the meal itself, <b>without asking Drive</b>: saving an unrelated edit keeps
 * working while Drive is down. Only ids that are new to the meal go to the {@link
 * RecipeFileLookup}.
 *
 * <p><b>Not in a transaction.</b> The lookup calls Drive over the network and may take seconds, so
 * the caller must run this before the service's own transaction starts. This class has no
 * transaction of its own and must not be called from inside one.
 */
@Component
public class RecipeResolver {

  private final ObjectProvider<RecipeFileLookup> lookup;

  /**
   * Creates the resolver.
   *
   * @param lookup the Drive lookup, provided by the {@code recipes} module; optional, so the
   *     catalog works (with no new files) where the module is absent
   */
  public RecipeResolver(ObjectProvider<RecipeFileLookup> lookup) {
    this.lookup = lookup;
  }

  /**
   * Resolves the posted ids.
   *
   * @param userId the {@code app_user} id of the person saving the form
   * @param householdId the household whose recipe folder the new files must be in
   * @param current the files the meal carries now; empty for a meal being created
   * @param postedIds the ids the form posted, in the order the person arranged them; {@code null}
   *     means none. Repeats are ignored.
   * @return the files for the posted ids in the posted order: linked ones as stored, new ones as
   *     Drive reports them
   * @throws InvalidMealException with {@code RECIPE_UNKNOWN} if an id is malformed or a new id is
   *     not in the household's folder, {@code RECIPE_LIMIT} if more than 10 different ids were
   *     posted (nothing is asked from Drive then), or {@code RECIPES_UNAVAILABLE} if a new id needs
   *     Drive and Drive cannot be reached or no lookup exists
   */
  public List<RecipeFile> resolve(
      long userId, long householdId, List<RecipeFile> current, List<String> postedIds) {
    Set<String> wanted = new LinkedHashSet<>(postedIds == null ? List.of() : postedIds);
    for (String id : wanted) {
      if (!RecipeFile.isValidId(id)) {
        throw new InvalidMealException(MealProblem.RECIPE_UNKNOWN);
      }
    }
    if (wanted.size() > RecipeFile.MAX_PER_MEAL) {
      throw new InvalidMealException(MealProblem.RECIPE_LIMIT);
    }
    Map<String, RecipeFile> known = new LinkedHashMap<>();
    current.forEach(file -> known.put(file.fileId(), file));
    List<String> fresh = wanted.stream().filter(id -> !known.containsKey(id)).toList();
    Map<String, RecipeFile> found = fresh.isEmpty() ? Map.of() : lookUp(userId, householdId, fresh);
    List<RecipeFile> result = new ArrayList<>();
    for (String id : wanted) {
      RecipeFile file = known.containsKey(id) ? known.get(id) : found.get(id);
      if (file == null) {
        throw new InvalidMealException(MealProblem.RECIPE_UNKNOWN);
      }
      result.add(file);
    }
    return result;
  }

  private Map<String, RecipeFile> lookUp(long userId, long householdId, List<String> ids) {
    RecipeFileLookup service = lookup.getIfAvailable();
    if (service == null) {
      throw new InvalidMealException(MealProblem.RECIPES_UNAVAILABLE);
    }
    try {
      return service.find(userId, householdId, ids);
    } catch (RecipesUnavailableException unavailable) {
      throw new InvalidMealException(MealProblem.RECIPES_UNAVAILABLE);
    }
  }
}
