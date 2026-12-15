package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.shared.web.RecipesSwitchSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Tells the meal controllers whether the recipes feature is on, so they read or ignore the posted
 * recipe files.
 *
 * <p>The catalog may not depend on the {@code recipes} module, so it asks the shared {@link
 * RecipesSwitchSource} that module publishes. The bean is optional (a slice of the app has no
 * recipes module), and a missing bean counts as "off", the same rule as the page's {@code
 * ctx.recipes()}.
 */
@Component
class RecipesSwitch {

  private final ObjectProvider<RecipesSwitchSource> source;

  RecipesSwitch(ObjectProvider<RecipesSwitchSource> source) {
    this.source = source;
  }

  /**
   * Whether the recipes feature is switched on.
   *
   * @return {@code true} when the module publishes its switch and it is on
   */
  boolean on() {
    return source.stream().anyMatch(RecipesSwitchSource::enabled);
  }
}
