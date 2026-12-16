package hu.lasterbergamot.mealmagician.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.net.URI;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The wizard with a recipe folder (#229) in a phone-sized and a desktop-sized window: a household
 * with no meals at all asks for a week with recipes, sees a recipe file as a card with its link and
 * the number of new meals, accepts and finds the new meal on the plan; then it picks another recipe
 * for one slot, which makes its meal and plans it in one step.
 *
 * <p>The stack runs with {@code fake-ai} and {@code fake-drive} (compose.e2e.yml), so nothing here
 * reaches Google. A folder belongs to one household, so the test disconnects it at the end, also
 * when it fails. Screenshots go to {@code build/e2e-screenshots}.
 */
class AssistantRecipesE2ETest {

  private static final String BASE_URL =
      System.getProperty("e2e.baseUrl", "http://localhost:18080");

  /** Tailwind's {@code lg} breakpoint: the week is a table from this width, a list below it. */
  private static final int DESKTOP_FROM = 1024;

  private static Playwright playwright;
  private static Browser browser;

  @BeforeAll
  static void launchBrowser() {
    playwright = Playwright.create();
    // Same mapping as the other browser tests: the browser must reach the stub provider as "oidc".
    browser =
        playwright
            .chromium()
            .launch(
                new BrowserType.LaunchOptions()
                    .setArgs(List.of("--host-resolver-rules=MAP oidc 127.0.0.1")));
  }

  @AfterAll
  static void closeBrowser() {
    browser.close();
    playwright.close();
  }

  @ParameterizedTest(name = "{0} ({1}x{2})")
  @CsvSource({"phone, 390, 844", "desktop, 1280, 800"})
  void aWeekAndASlotCanUseRecipesThatHaveNoMealYet(String device, int width, int height) {
    LocalDate monday =
        LocalDate.now(ZoneId.of("Europe/Budapest"))
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    // The script puts the recipe on Sunday's lunch.
    String sunday = monday.plusDays(6) + "/LUNCH";

    try (BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, height))) {
      Page page = context.newPage();
      signIn(page);
      createHousehold(page, "E2E recipe wizard " + device + " " + System.nanoTime());
      try {
        connectFolder(page, "fakefolder-alpha");
        page.navigate(BASE_URL + "/plan");
        click(page.locator("#plan-assistant-week"));
        page.locator("dialog#assistant-sheet[open]").waitFor();
        sheetLoaded(page, "#assistant-request-form");
        assertThat(page.locator("#assistant-request-form").textContent())
            .contains("A receptmappában lévő fájlok nevét is láthatja.");
        page.locator("#assistant-request").fill("Legyen benne recept is");
        page.locator("#assistant-request-form button[type=submit]").click();

        // The card shows the file as a dish, with a link that opens it in a new tab.
        Locator card = page.locator("[data-idea]:has-text('Recept megnyitása')");
        card.waitFor();
        Locator link = card.locator("a[target=_blank]");
        assertThat(link.getAttribute("href")).startsWith("https://drive.google.com/open?id=");
        assertThat(link.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
        String dish = card.locator("p").first().textContent().strip();
        assertThat(page.locator("#assistant-new-meals").textContent()).contains("új ételek: 1.");
        click(card);
        shots(page, device, "draft");

        // The household has no meals yet, so the recipe alone makes the draft acceptable.
        click(page.locator("#assistant-accept"));
        page.locator("#assistant-notice:has-text('Bekerült a hetedbe')").waitFor();
        group(page, sunday).locator("[data-slot-id]:has-text('" + dish + "')").waitFor();

        // One slot: the dashed row makes the meal and plans it.
        // Lunch, because the plan hides the rows that are empty all week.
        String lunch = monday + "/LUNCH";
        click(add(page, lunch));
        sheetLoaded(page, "#pick-assistant-form");
        page.locator("#pick-assistant-form button[type=submit]").click();
        Locator row = page.locator("#pick-assistant form[data-recipe] button");
        row.waitFor();
        String second = row.locator("span").first().textContent().strip();
        assertThat(second).isNotEqualTo(dish);
        shots(page, device, "slot");
        row.click();
        group(page, lunch).locator("[data-slot-id]:has-text('" + second + "')").waitFor();

        assertThat(
                (Boolean)
                    page.evaluate(
                        "document.documentElement.scrollWidth <= document.documentElement.clientWidth"))
            .as("no horizontal scrolling on %s", device)
            .isTrue();
      } finally {
        freeTheFolder(page);
      }
    }
  }

  /** Connects the recipe folder the way an owner does, on the households page. */
  private static void connectFolder(Page page, String folder) {
    page.navigate(BASE_URL + "/households");
    page.locator("#recipe-folder-link").fill(folder);
    page.locator("#recipe-folder form button[type=submit]").click();
    page.locator("#recipe-folder:has-text('Csatlakoztatva')").waitFor();
  }

  /**
   * Cleans up after a failed or finished run: a folder belongs to one household, so a folder left
   * connected would make the next test's connect fail. Nothing to disconnect is fine.
   */
  private static void freeTheFolder(Page page) {
    try {
      disconnectFolder(page);
    } catch (RuntimeException alreadyDisconnectedOrGone) {
      // The point is only that the folder is free; the test's own failure is the one to report.
    }
  }

  /** Disconnects the connected folder, so another run can use it. */
  private static void disconnectFolder(Page page) {
    page.navigate(BASE_URL + "/households");
    Locator disconnect = page.locator("#recipe-folder button:has-text('Leválasztás')").first();
    disconnect.waitFor(
        new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED).setTimeout(5000));
    disconnect.click();
    Locator confirm = page.locator("dialog[role=alertdialog][open]");
    confirm.waitFor();
    confirm.locator("button:has-text('Leválasztás')").click();
    page.locator("#recipe-folder:has-text('Oszd meg a mappát')").waitFor();
  }

  /**
   * The box of one day and slot type in the layout this window shows: the phone's row (an {@code
   * li}) below {@code lg}, the desktop's cell (a {@code div}) from {@code lg} up. The window's
   * width picks it, not {@code :visible}. Right after a save reloads the page, the stylesheet may
   * not apply yet, and then both layouts count as visible (a strict-mode violation).
   */
  private static Locator group(Page page, String key) {
    String tag = page.viewportSize().width < DESKTOP_FROM ? "li" : "div";
    return page.locator(tag + "[data-group='" + key + "']");
  }

  /** The add control of one day and slot type, in the layout this window shows. */
  private static Locator add(Page page, String key) {
    return group(page, key).locator("a[data-add='" + key + "']");
  }

  /** Scrolls to the middle first, because the phone's tab bar covers the bottom edge. */
  private static void click(Locator locator) {
    locator.evaluate("element => element.scrollIntoView({ block: 'center' })");
    locator.click();
  }

  /**
   * Waits until htmx has loaded a sheet's content and finished settling it. htmx attaches the
   * listeners of new content a few milliseconds after the swap, so typing straight away would be
   * lost; a person is slower than that, a test is not.
   */
  private static void sheetLoaded(Page page, String selector) {
    page.locator(selector).first().waitFor();
    page.waitForFunction(
        "() => document.querySelector('.htmx-added, .htmx-settling, .htmx-swapping') === null");
  }

  /** A viewport screenshot in both themes; the theme is switched on the page without a reload. */
  private static void shots(Page page, String device, String name) {
    for (String theme : List.of("light", "dark")) {
      page.evaluate("theme => { document.documentElement.dataset.theme = theme; }", theme);
      // The buttons fade their background, so wait for the colours to settle before the picture.
      page.waitForTimeout(400);
      page.screenshot(
          new Page.ScreenshotOptions()
              .setPath(
                  Path.of(
                      "build",
                      "e2e-screenshots",
                      "assistant-recipes-" + name + "-" + device + "-" + theme + ".png")));
    }
    page.evaluate("() => { document.documentElement.dataset.theme = 'light'; }");
  }

  /**
   * Signs in through the stub provider and lands on the plan or, for a new person, the households
   * page.
   */
  private static void signIn(Page page) {
    page.navigate(BASE_URL + "/");
    page.locator("a[href='/oauth2/authorization/google']").click();
    page.waitForURL(url -> URI.create(url).getPath().matches("/(plan|households)"));
  }

  private static void createHousehold(Page page, String name) {
    page.navigate(BASE_URL + "/households");
    page.locator("#create-name").fill(name);
    page.locator("#create-form button[type=submit]").click();
    page.locator("#households li:has-text('" + name + "')").waitFor();
  }
}
