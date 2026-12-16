package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.recipes.RecipesDisabledException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The one place that makes every {@code /recipes/**} route disappear while the module is off
 * ({@code mm.recipes.enabled=false}, the default).
 *
 * <p>The routes that other modules' pages load on their own (the meal form's recipe picker, the
 * folder status and the file check) answer {@code 204 No Content} with no body, which htmx swaps in
 * as nothing, so the host page shows no picker and no error. Every other route answers 404, exactly
 * like a page that does not exist. Doing it in an interceptor means no handler can forget the
 * check, and it runs before the controller's arguments are resolved. It is the same pattern as the
 * assistant's gate.
 */
@Configuration(proxyBeanMethods = false)
class RecipesGate implements WebMvcConfigurer {

  /** The routes a host page loads by itself; they answer 204 while the module is off. */
  private static final Set<String> QUIET_GET_PATHS =
      Set.of("/recipes/folder", "/recipes/check", "/recipes/options");

  private final RecipeService recipes;

  /**
   * Creates the gate.
   *
   * @param recipes says whether the module is on
   */
  RecipesGate(RecipeService recipes) {
    this.recipes = recipes;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(new Check()).addPathPatterns("/recipes/**");
  }

  /** Answers 204 or 404 and stops the request while the module is off. */
  private final class Check implements HandlerInterceptor {

    @Override
    public boolean preHandle(
        HttpServletRequest request, HttpServletResponse response, Object handler) {
      if (recipes.enabled()) {
        return true;
      }
      if ("GET".equals(request.getMethod()) && QUIET_GET_PATHS.contains(request.getRequestURI())) {
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return false;
      }
      throw new RecipesDisabledException();
    }
  }
}
