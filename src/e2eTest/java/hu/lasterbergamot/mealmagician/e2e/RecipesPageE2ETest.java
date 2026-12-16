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
 * The recipes page (#204) in a phone-sized and a desktop-sized window, against the made-up Drive
 * ({@code fake-drive}): the owner's empty state, connecting {@code fakefolder-alpha} through the
 * folder card on the household page (#202), the Meals | Recipes switch, search, the "Not linked
 * yet" filter and "Make a meal" through the meal form (#203), after which the file is no longer
 * listed as not linked. Pictures of each state go to {@code build/e2e-screenshots}.
 *
 * <p>It needs the folder card (#202) and the form that reads {@code ?recipe=} (#203), so it only
 * passes once both are merged. Each run creates its own household, so other tests' files never show
 * up. The labels in the assertions are the Hungarian ones, the app's default language.
 */
class RecipesPageE2ETest {

  private static final String BASE_URL =
      System.getProperty("e2e.baseUrl", "http://localhost:18080");
  private static final String RESULTS = "#recipes-results";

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
  void theOwnerFiltersTheFilesAndMakesAMealFromOne(String device, int width, int height) {
    try (BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, height))) {
      Page page = context.newPage();
      signIn(page);
      createHousehold(page, "E2E receptek " + device + " " + System.nanoTime());
      try {
        flow(page, device);
      } finally {
        // A folder belongs to one household only and other browser tests connect the same fake
        // folders, so leave it free even when a step above failed.
        disconnect(page);
      }
    }
  }

  private static void flow(Page page, String device) {

    // No folder yet: the owner is told where to connect one.
    page.navigate(BASE_URL + "/recipes");
    page.locator("h2:has-text('Még nincs receptmappa')").waitFor();
    assertThat(page.locator(RESULTS).textContent()).contains("Háztartás oldalon");
    shot(page, device, "no-folder");

    // Connect the made-up folder through the card on the household page.
    page.navigate(BASE_URL + "/households");
    page.locator("#recipe-folder-link").fill("fakefolder-alpha");
    page.locator("#recipe-folder form button[type=submit]").click();
    page.locator("#recipe-folder:has-text('Csatlakoztatva')").waitFor();

    // The Meals page has the switch; it leads to the recipes page, and the Meals tab stays lit.
    page.navigate(BASE_URL + "/meals");
    Locator switchNav = page.locator("nav[aria-label='Ételek és receptek']");
    assertThat(switchNav.locator("a[aria-current='page']").textContent()).contains("Ételek");
    shot(page, device, "meals-switch");
    switchNav.locator("a:has-text('Receptek')").click();
    page.waitForURL(url -> URI.create(url).getPath().equals("/recipes"));
    assertThat(
            page.locator("nav[aria-label='Ételek és receptek'] a[aria-current='page']")
                .textContent())
        .contains("Receptek");
    assertThat(
            page.locator("nav[aria-label='Fő navigáció']:visible a[href='/meals'][aria-current]")
                .count())
        .isEqualTo(1);

    // All five files of the folder, with their type icons and the subfolder of one of them.
    page.locator(RESULTS + " h2:has-text('Lecsó')").waitFor();
    assertThat(page.locator(RESULTS + " h2").allTextContents()).hasSize(5);
    assertThat(page.locator(RESULTS).textContent()).contains("Sütemények");
    shot(page, device, "list");

    // Search by name swaps only the list and keeps the address in step.
    page.locator("#recipes-q").fill("lecs");
    page.locator(RESULTS + " h2:has-text('Húsleves')").waitFor(hidden());
    assertThat(page.locator(RESULTS + " h2").allTextContents()).hasSize(1);
    assertThat(page.url()).contains("q=lecs");
    page.locator("#recipes-q").fill("");
    page.locator(RESULTS + " h2:has-text('Húsleves')").waitFor();

    // Not linked yet: nothing is linked, so all five; the state is in the address.
    page.locator(RESULTS + " button[aria-pressed]:has-text('Még nincs hozzákapcsolva')").click();
    page.locator(RESULTS + " button[aria-pressed='true']").waitFor();
    assertThat(page.url()).contains("unlinked=true");
    assertThat(page.locator(RESULTS + " h2").allTextContents()).hasSize(5);
    shot(page, device, "unlinked");

    // Make a meal from Lecsó: the form opens with the name filled in and the file linked.
    Locator makeMeal =
        page.locator(RESULTS + " li:has(h2:has-text('Lecsó')) a:has-text('Étel létrehozása')");
    assertThat(makeMeal.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    makeMeal.click();
    page.waitForURL(url -> url.contains("/meals/new?recipe=fakefile-lecso"));
    assertThat(page.locator("#meal-name").inputValue()).isEqualTo("Lecsó");
    page.locator("#meal-form button[type=submit]").click();
    page.waitForURL(url -> !URI.create(url).getPath().equals("/meals/new"));

    // The file is no longer "Not linked yet" and now names its meal.
    page.navigate(BASE_URL + "/recipes?unlinked=true");
    page.locator(RESULTS + " h2:has-text('Húsleves')").waitFor();
    assertThat(page.locator(RESULTS + " h2").allTextContents()).hasSize(4);
    assertThat(page.locator(RESULTS + " h2:has-text('Lecsó')").count()).isZero();
    page.navigate(BASE_URL + "/recipes");
    Locator lecso = page.locator(RESULTS + " li:has(h2:has-text('Lecsó'))");
    // The row also has the "make a meal" link, /meals/new?recipe=..., which is not a linked meal.
    assertThat(lecso.locator("a[href^='/meals/']:not([href^='/meals/new'])").textContent())
        .contains("Lecsó");
    shot(page, device, "linked");

    assertThat(
            (Boolean)
                page.evaluate(
                    "document.documentElement.scrollWidth <= document.documentElement.clientWidth"))
        .as("no horizontal scrolling on %s", device)
        .isTrue();
  }

  /** Disconnects the recipe folder through the household page's card, if one is connected. */
  private static void disconnect(Page page) {
    page.navigate(BASE_URL + "/households");
    page.locator("#recipe-folder").waitFor();
    Locator button = page.locator("#recipe-folder button:has-text('Leválasztás')");
    if (button.count() > 0) {
      button.first().click();
      page.locator("dialog[role=alertdialog][open] button:has-text('Leválasztás')").click();
      page.locator("#recipe-folder:has-text('Oszd meg a mappát')").waitFor();
    }
  }

  private static Locator.WaitForOptions hidden() {
    return new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN);
  }

  private static void shot(Page page, String device, String state) {
    // The buttons fade their background, so wait for the colours to settle before the picture.
    page.waitForTimeout(400);
    page.screenshot(
        new Page.ScreenshotOptions()
            .setPath(
                Path.of("build", "e2e-screenshots", "recipes-" + state + "-" + device + ".png")));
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
