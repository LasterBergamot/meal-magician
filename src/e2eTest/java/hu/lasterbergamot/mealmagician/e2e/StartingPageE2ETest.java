package hu.lasterbergamot.mealmagician.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.Cookie;
import hu.lasterbergamot.mealmagician.e2e.SleepyServer.Mode;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The "starting up" page (#212): what a returning visitor sees while the app wakes up. {@link
 * SleepyServer} plays the sleeping app. The sign-in page is the page people ask for here, because
 * it needs no sign-in.
 */
class StartingPageE2ETest {

  private static final String BASE_URL =
      System.getProperty("e2e.baseUrl", "http://localhost:18080");
  private static final String WANTED = "/login?wanted=1";
  private static final String ANY_STARTING_TEXT = "[data-starting-language]";

  private static Playwright playwright;
  private static Browser browser;

  private SleepyServer server;
  private BrowserContext context;

  @BeforeAll
  static void launchBrowser() {
    playwright = Playwright.create();
    browser = playwright.chromium().launch();
  }

  @AfterAll
  static void closeBrowser() {
    browser.close();
    playwright.close();
  }

  @BeforeEach
  void startServer() throws IOException {
    server = new SleepyServer(BASE_URL);
    context = browser.newContext(new Browser.NewContextOptions().setViewportSize(390, 844));
  }

  @AfterEach
  void stopServer() {
    context.close();
    server.close();
  }

  @ParameterizedTest
  @ValueSource(strings = {"HOLDING", "REFUSING"})
  void aSleepingAppShowsThePageAndThenOpensTheWantedAddress(Mode asleep) {
    Page page = returningVisitor();
    server.become(asleep);

    // Returns when everything on the page is loaded, so nothing on it waits for the sleeping app.
    page.navigate(server.url() + WANTED);

    assertThat(heading(page, "Ébredezik az alkalmazás")).isVisible();
    assertThat(heading(page, "Waking up")).isHidden();
    assertThat(page.url()).isEqualTo(server.url() + WANTED);

    server.become(Mode.AWAKE);

    assertThat(signInLink(page)).isVisible();
    assertThat(page.url()).isEqualTo(server.url() + WANTED);
    assertThat(page.locator(ANY_STARTING_TEXT)).hasCount(0);
  }

  @Test
  void itUsesTheVisitorsLanguageAndTheme() {
    context.addCookies(
        List.of(
            new Cookie("mm_lang", "en").setUrl(server.url()),
            new Cookie("mm_theme", "dark").setUrl(server.url())));
    Page page = returningVisitor();
    server.become(Mode.REFUSING);

    page.navigate(server.url() + WANTED);

    assertThat(heading(page, "Waking up")).isVisible();
    assertThat(heading(page, "Ébredezik az alkalmazás")).isHidden();
    assertThat(page.locator("html")).hasAttribute("lang", "en");
    assertThat(page.locator("html")).hasAttribute("data-theme", "dark");
  }

  @Test
  void anAwakeAppOpensDirectlyWithoutAskingAnything() {
    Page page = returningVisitor();

    page.navigate(server.url() + WANTED);

    assertThat(signInLink(page)).isVisible();
    assertThat(server.paths()).doesNotContain("/actuator/health");
  }

  @Test
  void aSlowConnectionDoesNotEndInALoop() {
    Page page = returningVisitor();
    server.become(Mode.SLOW_PAGES);

    page.navigate(server.url() + WANTED);

    assertThat(signInLink(page)).isVisible();
    long asked = server.paths().stream().filter("/login"::equals).count();
    assertThat(asked).as("first visit, the slow load and one reload").isEqualTo(3);
  }

  @Test
  void theAppsOwnErrorPageIsNotHidden() {
    Page page = returningVisitor();
    server.become(Mode.FAILING);

    page.navigate(server.url() + WANTED);

    assertThat(page.locator("body")).hasText(SleepyServer.OWN_ERROR);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "location.href = '/share/abc'",
        "location.href = '/oauth2/authorization/google'",
        "document.querySelector('form[action=\"/language\"]').submit()"
      })
  void shareLinksSignInAndFormPostsNeverGetThePage(String leave) {
    Page page = returningVisitor();
    server.become(Mode.HOLDING);

    page.evaluate("() => { window.leaving = true; setTimeout(() => { " + leave + "; }, 0); }");
    // Longer than the worker's patience of two seconds.
    page.waitForTimeout(3500);

    // The "starting up" page asks for the app's health as soon as it opens, so it never opened.
    assertThat(server.paths()).doesNotContain("/actuator/health");

    server.become(Mode.AWAKE);
    // The held request itself gets its answer; the address differs per case (a language change
    // comes
    // back to the sign-in page), so wait for the new document instead.
    page.waitForFunction("() => !window.leaving && document.readyState === 'complete'");
    assertThat(page.locator(ANY_STARTING_TEXT)).hasCount(0);
  }

  @Test
  void itGivesUpAfterAWhileAndCanBeAskedAgain() {
    Page page = returningVisitor();
    context.clock().install();
    server.become(Mode.REFUSING);
    page.navigate(server.url() + WANTED);
    assertThat(heading(page, "Ébredezik az alkalmazás")).isVisible();

    context.clock().fastForward("02:00");

    assertThat(heading(page, "Ez most a szokásosnál tovább tart")).isVisible();
    assertThat(heading(page, "Ébredezik az alkalmazás")).isHidden();

    server.become(Mode.AWAKE);
    page.locator("[data-starting-retry]:visible").click();

    assertThat(signInLink(page)).isVisible();
  }

  /** Somebody who has been here before: their browser has installed the service worker. */
  private Page returningVisitor() {
    Page page = context.newPage();
    page.navigate(server.url() + "/login");
    page.waitForFunction("() => navigator.serviceWorker.controller !== null");
    return page;
  }

  private static Locator heading(Page page, String text) {
    return page.locator("h1", new Page.LocatorOptions().setHasText(text));
  }

  private static Locator signInLink(Page page) {
    return page.locator("a[href='/oauth2/authorization/google']");
  }
}
