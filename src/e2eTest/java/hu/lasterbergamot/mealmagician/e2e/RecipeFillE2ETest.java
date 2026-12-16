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
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * "Fill in from the recipe" on the meal form (#231) in a phone-sized and a desktop-sized window:
 * the button shows once a recipe is linked, the proposals land in the form's own fields next to
 * what the person typed, with several recipes the person chooses one, and only saving keeps
 * anything. Then the chat opens a recipe it is asked about.
 *
 * <p>The stack runs with {@code fake-ai} and {@code fake-drive}, so nothing here reaches Google;
 * the scripted model proposes the same dish for every file.
 */
class RecipeFillE2ETest {

  private static final String BASE_URL =
      System.getProperty("e2e.baseUrl", "http://localhost:18080");

  /** Tailwind's {@code lg} breakpoint: the week is a table from this width, a list below it. */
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
  void aLinkedRecipeFillsInWhatTheFormDoesNotHaveYet(String device, int width, int height) {
    try (BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, height))) {
      Page page = context.newPage();
      signIn(page);
      createHousehold(page, "E2E recipe fill " + device + " " + System.nanoTime());
      try {
        connectFolder(page, "fakefolder-alpha");
        page.navigate(BASE_URL + "/meals/new");
        Locator button = page.locator("#recipe-fill-button");
        button.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        assertThat(button.isVisible()).as("no recipe is linked yet").isFalse();

        // What the person typed first, in another spelling than the proposals.
        page.locator("#meal-name").fill("Vasárnapi rakott");
        page.locator("#meal-tags").fill("Egytaletel, ünnepi");
        page.locator("#meal-ingredients").fill("Krumpli");
        page.locator("#meal-ingredients").press("Enter");
        pickRecipe(page, "rakott", "fakefile-rakottkrumpli");
        button.waitFor();
        assertThat(button.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);

        click(button);
        page.locator("#recipe-fill-result").waitFor();
        assertThat(page.locator("#recipe-fill-result").textContent())
            .contains("Rakott krumpli.docx", "tojás", "egytálétel");
        assertThat(ingredients(page)).containsExactly("Krumpli", "tojás", "kolbász");
        assertThat(page.locator("li[data-suggested]").count()).isEqualTo(2);
        assertThat(page.locator("#meal-tags").inputValue()).isEqualTo("Egytaletel, ünnepi");
        assertThat(page.locator("#meal-name").inputValue()).isEqualTo("Vasárnapi rakott");
        button.evaluate("element => element.scrollIntoView({ block: 'start' })");
        shots(page, device, "result");

        // A second recipe: the person says which one to read. A new tag is put behind the others.
        page.locator("#meal-tags").fill("ünnepi");
        pickRecipe(page, "lecs", "fakefile-lecso");
        click(page.locator("#recipe-fill-button"));
        Locator choice = page.locator("#recipe-fill button[name=file]:has-text('Lecsó')");
        choice.waitFor();
        assertThat(choice.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
        shots(page, device, "choose");
        click(choice);
        page.locator("#recipe-fill-result:has-text('Lecsó')").waitFor();
        assertThat(page.locator("#meal-tags").inputValue()).isEqualTo("ünnepi, egytálétel");
        assertThat(ingredients(page)).containsExactly("Krumpli", "tojás", "kolbász");
        assertThat(page.url()).as("nothing was saved").endsWith("/meals/new");
        assertThat(
                (Boolean)
                    page.evaluate(
                        "document.documentElement.scrollWidth <= document.documentElement.clientWidth"))
            .as("no horizontal scrolling on %s", device)
            .isTrue();

        // Taking a proposal out again and saving keeps exactly what the form shows.
        click(page.locator("li[data-suggested]:has-text('kolbász') button"));
        // Removing a chip moves the focus into the search, whose open list covers the Save button.
        page.locator("#meal-ingredients").press("Escape");
        click(page.locator("#meal-form button[type=submit]"));
        page.waitForURL(url -> URI.create(url).getPath().equals("/meals"));
        page.locator("#meal-results a:has-text('Vasárnapi rakott')").first().click();
        page.waitForURL(url -> URI.create(url).getPath().matches("/meals/\\d+"));
        assertThat(page.locator("main").textContent())
            .contains("Krumpli", "tojás", "egytálétel")
            .doesNotContain("kolbász");

        // The wizard opens a recipe when somebody asks what is in it.
        page.navigate(BASE_URL + "/assistant");
        page.locator("#chat-message").fill("Mi kell ehhez a recepthez?");
        click(page.locator("#chat-form button[type=submit]"));
        page.locator("#chat-thread:has-text('Opened: OK')").waitFor();
      } finally {
        freeTheFolder(page);
      }
    }
  }

  /** Links a recipe file through the form's picker. */
  private static void pickRecipe(Page page, String query, String fileId) {
    page.locator("#meal-recipes").pressSequentially(query);
    Locator row = page.locator("#meal-recipes-listbox [role=option][data-value='" + fileId + "']");
    row.waitFor();
    row.click();
  }

  private static List<Object> ingredients(Page page) {
    return List.copyOf(
        (List<?>)
            page.evaluate(
                "[...document.querySelectorAll('input[type=hidden][name=ingredients]')]"
                    + ".map(input => input.value)"));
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

  /** Scrolls to the middle first, because the phone's tab bar covers the bottom edge. */
  private static void click(Locator locator) {
    locator.evaluate("element => element.scrollIntoView({ block: 'center' })");
    locator.click();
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
                      "recipe-fill-" + name + "-" + device + "-" + theme + ".png")));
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
