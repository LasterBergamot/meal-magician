package hu.lasterbergamot.mealmagician.shared.web;

import hu.lasterbergamot.mealmagician.shared.i18n.Messages;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Puts a {@link ViewContext} named {@code ctx} into the model of every controller, so no controller
 * has to remember to pass the translation helper, the shell's data or the CSRF token to its
 * templates.
 */
@ControllerAdvice
public class ViewContextAdvice {

  private final Messages messages;
  private final ObjectProvider<CsrfMetaSource> csrfSource;
  private final ObjectProvider<HouseholdNavSource> householdSource;
  private final ObjectProvider<ShellUserSource> userSource;
  private final ObjectProvider<AssistantSwitchSource> assistantSource;
  private final ObjectProvider<RecipesSwitchSource> recipesSource;

  /**
   * Creates the advice.
   *
   * @param messages the translation helper
   * @param csrfSource the CSRF token source; absent until Spring Security is configured
   * @param householdSource the shell's household source; absent in slices without the household
   *     module
   * @param userSource the shell's person source; absent in slices without the identity module, in
   *     which case every page is laid out as anonymous
   * @param assistantSource says whether the assistant is on; absent in slices without the assistant
   *     module, in which case the Wizard's navigation is left out
   * @param recipesSource says whether the recipes module is on; absent in slices without the
   *     module, in which case it counts as off
   */
  public ViewContextAdvice(
      Messages messages,
      ObjectProvider<CsrfMetaSource> csrfSource,
      ObjectProvider<HouseholdNavSource> householdSource,
      ObjectProvider<ShellUserSource> userSource,
      ObjectProvider<AssistantSwitchSource> assistantSource,
      ObjectProvider<RecipesSwitchSource> recipesSource) {
    this.messages = messages;
    this.csrfSource = csrfSource;
    this.householdSource = householdSource;
    this.userSource = userSource;
    this.assistantSource = assistantSource;
    this.recipesSource = recipesSource;
  }

  /**
   * Builds the context for one request.
   *
   * @param request the current request
   * @return the context: {@code csrf} is {@code null} when there is no token source or no token,
   *     {@code household} is {@code null} when there is no household to show, {@code user} is
   *     {@code null} for an anonymous request, {@code admin} is {@code true} for instance admins,
   *     {@code active} is the navigation destination the path belongs to and {@code theme} comes
   *     from the {@code mm_theme} cookie, {@code assistant} says whether the Wizard is on and
   *     {@code recipes} whether the recipes module is on
   */
  @ModelAttribute("ctx")
  public ViewContext viewContext(HttpServletRequest request) {
    CsrfMetaSource csrf = csrfSource.getIfAvailable();
    HouseholdNavSource households = householdSource.getIfAvailable();
    ShellUserSource users = userSource.getIfAvailable();
    AssistantSwitchSource assistants = assistantSource.getIfAvailable();
    RecipesSwitchSource recipes = recipesSource.getIfAvailable();
    return new ViewContext(
        messages,
        csrf == null ? null : csrf.from(request),
        households == null ? null : households.from(request),
        // Answered by Spring Security's request wrapper ("ROLE_" is added); false when anonymous.
        request.isUserInRole("ADMIN"),
        users == null ? null : users.from(request),
        NavDestination.matching(request.getRequestURI()),
        theme(request),
        assistants != null && assistants.enabled(),
        recipes != null && recipes.enabled());
  }

  /** Reads the {@code mm_theme} cookie; any problem with it means {@link Theme#SYSTEM}. */
  private static Theme theme(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
    if (cookies != null) {
      for (Cookie cookie : cookies) {
        if (Theme.COOKIE_NAME.equals(cookie.getName())) {
          return Theme.fromCookie(cookie.getValue());
        }
      }
    }
    return Theme.SYSTEM;
  }
}
