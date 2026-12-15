package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.shared.web.RecipesSwitchSource;
import org.springframework.stereotype.Component;

/**
 * Publishes the recipes module's on/off setting to the app shell (see {@link RecipesSwitchSource}),
 * so pages show recipe features only while the module is on.
 */
@Component
class RecipesSwitchBean implements RecipesSwitchSource {

  private final RecipeService recipes;

  /**
   * Creates the bean.
   *
   * @param recipes says whether the module is on
   */
  RecipesSwitchBean(RecipeService recipes) {
    this.recipes = recipes;
  }

  @Override
  public boolean enabled() {
    return recipes.enabled();
  }
}
