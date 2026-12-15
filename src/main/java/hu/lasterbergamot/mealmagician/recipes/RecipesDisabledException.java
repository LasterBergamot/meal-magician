package hu.lasterbergamot.mealmagician.recipes;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A recipes feature was used while the module is switched off ({@code mm.recipes.enabled=false},
 * the default). It answers 404, so the routes look as if they did not exist.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class RecipesDisabledException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public RecipesDisabledException() {
    super("The recipes feature is switched off");
  }
}
