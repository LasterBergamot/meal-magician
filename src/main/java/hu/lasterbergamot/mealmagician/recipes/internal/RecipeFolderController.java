package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.household.OwnerOnlyException;
import hu.lasterbergamot.mealmagician.identity.SignedInUser;
import hu.lasterbergamot.mealmagician.recipes.FolderProblem;
import hu.lasterbergamot.mealmagician.recipes.FolderRefusedException;
import hu.lasterbergamot.mealmagician.recipes.FolderStatus;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.shared.i18n.SupportedLocales;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The recipe folder card on the households page (#202): the owner connects, checks, refreshes and
 * disconnects the household's Google Drive recipe folder.
 *
 * <p>The card is not part of the households module's templates. The page loads it with {@code
 * hx-get} once it is open, because the household module may not depend on this one, and because
 * reading the folder can take a few seconds. Every action answers with the card again, so htmx
 * swaps it in place.
 *
 * <p>Only the owner sees the card, so only the owner may act. A plain member's {@code GET} answers
 * 204 (no card and no error), and each {@code POST} answers 403. The service itself lets any member
 * refresh, so the owner check for refresh lives here. A refused folder (a bad link, not shared, not
 * theirs) answers 422 with the card, the message under the field and the typed link kept. While the
 * module is off, {@link RecipesGate} answers before this class runs.
 */
@Controller
@RequestMapping("/recipes/folder")
class RecipeFolderController {

  private static final String FRAGMENT = "recipes/_folder";

  /** The date and time as the person's language writes them, for example "2026. 12. 15. 10:30". */
  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT);

  private final RecipeService recipes;
  private final Clock clock;

  /**
   * Creates the controller.
   *
   * @param recipes the recipes service, which checks membership and does the Drive work
   * @param clock the application clock, used to show the local time of the last read
   */
  RecipeFolderController(RecipeService recipes, Clock clock) {
    this.recipes = recipes;
    this.clock = clock;
  }

  /**
   * Shows the card: the steps and the link field when no folder is connected, or the folder's name,
   * file count, last read time, Refresh and Disconnect when one is.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param response receives 204 for a plain member, so the page shows nothing
   * @param model receives the {@link RecipeFolderPage}
   * @return the card fragment; {@code null} for a plain member, whose 204 response is then complete
   */
  @GetMapping
  String show(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      HttpServletResponse response,
      Model model) {
    if (!household.isOwner()) {
      response.setStatus(HttpServletResponse.SC_NO_CONTENT);
      return null;
    }
    model.addAttribute("folder", page(recipes.status(user.userId(), household.id()), "", null));
    return FRAGMENT;
  }

  /**
   * Connects a folder by its link or id. The service checks it (shared with the app, a folder, the
   * person's own, not used by another household); a refusal is a 422 with the card and the reason.
   *
   * @param user the signed-in person; their address must own the folder in Drive
   * @param household the household of the request
   * @param link the folder link or id, as typed
   * @param response receives 422 when the folder is refused
   * @param model receives the {@link RecipeFolderPage}
   * @return the card fragment
   * @throws OwnerOnlyException (403) if the person is not the owner
   */
  @PostMapping
  String connect(
      @AuthenticationPrincipal SignedInUser user,
      CurrentHousehold household,
      @RequestParam(defaultValue = "") String link,
      HttpServletResponse response,
      Model model) {
    requireOwner(household);
    try {
      recipes.connect(user.userId(), user.getEmail(), household.id(), link);
      model.addAttribute("folder", page(recipes.status(user.userId(), household.id()), "", null));
    } catch (FolderRefusedException refused) {
      response.setStatus(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
      model.addAttribute(
          "folder", page(recipes.status(user.userId(), household.id()), link, refused.problem()));
    }
    return FRAGMENT;
  }

  /**
   * Loads the folder's file list again now, for the Refresh button.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param model receives the {@link RecipeFolderPage}
   * @return the card fragment, with a warning if Drive cannot be reached
   * @throws OwnerOnlyException (403) if the person is not the owner
   */
  @PostMapping("/refresh")
  String refresh(
      @AuthenticationPrincipal SignedInUser user, CurrentHousehold household, Model model) {
    requireOwner(household);
    FolderStatus status = recipes.refresh(user.userId(), household.id());
    model.addAttribute("folder", page(status, "", null));
    return FRAGMENT;
  }

  /**
   * Disconnects the folder after the owner confirmed it. Recipes already on meals stay there; no
   * new file can be picked until a folder is connected again.
   *
   * @param user the signed-in person
   * @param household the household of the request
   * @param model receives the {@link RecipeFolderPage}
   * @return the card fragment, now showing the connect form
   * @throws OwnerOnlyException (403) if the person is not the owner
   */
  @PostMapping("/disconnect")
  String disconnect(
      @AuthenticationPrincipal SignedInUser user, CurrentHousehold household, Model model) {
    requireOwner(household);
    recipes.disconnect(user.userId(), household.id());
    model.addAttribute("folder", page(recipes.status(user.userId(), household.id()), "", null));
    return FRAGMENT;
  }

  /**
   * Builds the card's model: the status, the formatted time of the last read and the refusal.
   *
   * @param status the folder's status
   * @param link the link the person typed, or {@code ""}
   * @param problem why the folder was refused, or {@code null}
   * @return the model for the card
   */
  private RecipeFolderPage page(FolderStatus status, String link, FolderProblem problem) {
    String checked =
        status.checkedAt() == null
            ? null
            : WHEN.withLocale(locale()).format(status.checkedAt().atZone(clock.getZone()));
    String error = problem == null ? null : RecipeFolderPage.errorKey(problem);
    return new RecipeFolderPage(status, checked, link, error);
  }

  /**
   * Refuses a plain member. Membership was already checked by the household's resolver, so this
   * only decides between "may act" and 403.
   *
   * @param household the household of the request
   * @throws OwnerOnlyException (403) if the person is not the owner
   */
  private static void requireOwner(CurrentHousehold household) {
    if (!household.isOwner()) {
      throw new OwnerOnlyException(household.id());
    }
  }

  private static Locale locale() {
    return SupportedLocales.normalize(LocaleContextHolder.getLocale());
  }
}
