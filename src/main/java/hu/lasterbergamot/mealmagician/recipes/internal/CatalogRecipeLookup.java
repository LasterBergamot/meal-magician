package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeFileLookup;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import java.util.Collection;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * The recipes module's answer to the catalog's question "which of these Drive files are in the
 * household's recipe folder?" ({@link RecipeFileLookup}). It only exists while the module is on, so
 * with the module off the catalog finds no bean and refuses new files (files already linked still
 * work), without this module being loaded at all.
 *
 * <p>The module depends on the catalog, never the other way round: the catalog declares the
 * interface and this class implements it.
 */
@Component
@ConditionalOnProperty(prefix = "mm.recipes", name = "enabled", havingValue = "true")
class CatalogRecipeLookup implements RecipeFileLookup {

  private final RecipeService recipes;

  /**
   * Creates the lookup.
   *
   * @param recipes the module's service, which scopes the answer to the household's own folder
   */
  CatalogRecipeLookup(RecipeService recipes) {
    this.recipes = recipes;
  }

  @Override
  public Map<String, RecipeFile> find(long userId, long householdId, Collection<String> fileIds) {
    return recipes.find(userId, householdId, fileIds);
  }
}
