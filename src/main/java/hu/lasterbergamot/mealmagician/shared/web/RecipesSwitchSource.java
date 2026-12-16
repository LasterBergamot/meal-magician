package hu.lasterbergamot.mealmagician.shared.web;

/**
 * Tells the pages whether the recipes module (Google Drive recipe files, D34) is switched on,
 * through {@link ViewContext#recipes()}, so they draw recipe features only while it is on.
 *
 * <p>The {@code recipes} module publishes the one bean of this type. The indirection exists because
 * {@code shared} may not depend on {@code recipes} (that would be a cycle), the same reason as
 * {@link AssistantSwitchSource}. When no bean is present (a slice without the module), the module
 * counts as off.
 */
@FunctionalInterface
public interface RecipesSwitchSource {

  /**
   * Whether the recipes module is switched on ({@code mm.recipes.enabled}).
   *
   * @return {@code true} when the module is on
   */
  boolean enabled();
}
