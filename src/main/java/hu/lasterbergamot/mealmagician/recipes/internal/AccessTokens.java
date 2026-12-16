package hu.lasterbergamot.mealmagician.recipes.internal;

/** Gives the Drive client an access token for the app's own account. */
@FunctionalInterface
public interface AccessTokens {

  /**
   * A token that is valid now, with the {@code drive.readonly} scope.
   *
   * @return the token value; never logged
   * @throws hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException if there is none
   */
  String accessToken();
}
