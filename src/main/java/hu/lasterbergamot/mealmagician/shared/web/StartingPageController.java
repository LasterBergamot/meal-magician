package hu.lasterbergamot.mealmagician.shared.web;

import hu.lasterbergamot.mealmagician.shared.i18n.Messages;
import hu.lasterbergamot.mealmagician.shared.i18n.SupportedLocales;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the "starting up" page (#212) to the service worker, which keeps a copy in the browser.
 *
 * <p>After a quiet period the app needs several seconds to start (PLAN.md D11, D17), and until then
 * the browser would show nothing. The service worker ({@code static/sw.js}) shows its copy of this
 * page instead. Nobody opens the address {@value #PATH} directly.
 *
 * <p>The page is public and the same for everybody: it has no personal or household data and starts
 * no session, which is what makes it the one page a browser may keep.
 */
@Controller
public class StartingPageController {

  /** The page's address; {@code static/sw.js} and {@code SecurityConfig} name it too. */
  public static final String PATH = "/starting";

  private final Messages messages;

  /**
   * Creates the controller.
   *
   * @param messages the translation helper
   */
  public StartingPageController(Messages messages) {
    this.messages = messages;
  }

  /**
   * Renders the page with the texts of every language, because the browser picks one later without
   * asking the server.
   *
   * @param model receives {@code languages}: one helper per language, the default language first
   * @return the template name
   */
  @GetMapping(PATH)
  public String starting(Model model) {
    model.addAttribute("languages", SupportedLocales.ALL.stream().map(messages::in).toList());
    return "starting/page";
  }
}
