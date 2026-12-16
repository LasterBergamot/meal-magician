package hu.lasterbergamot.mealmagician.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.Cookie;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The owner's recipe folder card on the households page (#202), at a phone and a desktop size: the
 * steps and the address, a refused link (422, its own message, the typed link kept), the connected
 * card, Refresh, the dark theme, and Disconnect behind its confirm. Each run connects its own fake
 * folder, so the two runs never meet "already connected" (the stack is shared with other tests).
 *
 * <p>Screenshots go to {@code build/e2e-screenshots}. The labels are the Hungarian ones, the app's
 * default language. Every button and field of the card must be at least 44 px tall.
 */
class RecipeFolderE2ETest {

  private static final String BASE_URL =
      System.getProperty("e2e.baseUrl", "http://localhost:18080");
  private static final String DRIVE = "https://drive.google.com/drive/folders/";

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

  @ParameterizedTest(name = "{0} ({1}x{2}) with {3}")
  @CsvSource({"phone, 390, 844, fakefolder-alpha", "desktop, 1280, 800, fakefolder-bravo"})
  void anOwnerConnectsRefreshesAndDisconnectsTheFolder(
      String device, int width, int height, String folder) {
    String household = "E2E mappa " + device + " " + System.nanoTime();

    try (BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, height))) {
      context.grantPermissions(List.of("clipboard-read", "clipboard-write"));
      Page page = context.newPage();
      signIn(page);
      createHousehold(page, household);
      page.navigate(BASE_URL + "/households");

      // Not connected: the steps, the address and the link field.
      page.locator("#recipe-folder").waitFor();
      assertThat(page.locator("#recipe-folder").textContent()).contains("Oszd meg a mappát");
      assertThat(page.locator("#recipe-folder-account").inputValue()).contains("@");
      touchTargetsAreAtLeast44(page, device);
      shot(page, device, "not-connected-light");

      // The Copy button puts the address on the clipboard.
      page.locator("#recipe-folder button:has-text('Másolás')").click();
      page.locator("#recipe-folder p[role=status]:has-text('Kimásolva')").waitFor();
      assertThat((String) page.evaluate("navigator.clipboard.readText()"))
          .isEqualTo(page.locator("#recipe-folder-account").inputValue());

      // A refused link: 422, its own message, and the typed text stays in the field.
      page.locator("#recipe-folder-link").fill("fakefolder-notshared");
      page.locator("#recipe-folder form button[type=submit]").click();
      page.locator("#recipe-folder:has-text('nem mutatja a mappát')").waitFor();
      settled(page, "#recipe-folder");
      assertThat(page.locator("#recipe-folder-link").inputValue())
          .isEqualTo("fakefolder-notshared");
      shot(page, device, "error-light");

      // Connect the folder: the card shows its name, file count and last read time.
      page.locator("#recipe-folder-link").fill(DRIVE + folder);
      page.locator("#recipe-folder form button[type=submit]").click();
      page.locator("#recipe-folder:has-text('Csatlakoztatva')").waitFor();
      settled(page, "#recipe-folder");
      String connected = page.locator("#recipe-folder").textContent();
      assertThat(connected).contains("Fájlok száma:").contains("Utoljára beolvasva");
      touchTargetsAreAtLeast44(page, device);
      shot(page, device, "connected-light");

      // Refresh keeps the folder and answers with the card again.
      page.locator("#recipe-folder button:has-text('Frissítés')").click();
      settled(page, "#recipe-folder");
      assertThat(page.locator("#recipe-folder:has-text('Csatlakoztatva')").count()).isEqualTo(1);

      // The dark theme (the cookie the shell writes): the connected card again.
      context.addCookies(List.of(new Cookie("mm_theme", "dark").setUrl(BASE_URL)));
      page.reload();
      page.locator("#recipe-folder:has-text('Csatlakoztatva')").waitFor();
      settled(page, "#recipe-folder");
      shot(page, device, "connected-dark");

      // Disconnect asks first; the confirm says the recipes on meals stay.
      page.locator("#recipe-folder button:has-text('Leválasztás')").first().click();
      Locator confirm = page.locator("dialog[role=alertdialog][open]");
      confirm.waitFor();
      assertThat(confirm.textContent()).contains("receptek megmaradnak");
      shot(page, device, "disconnect-dark");
      confirm.locator("button:has-text('Leválasztás')").click();
      page.locator("#recipe-folder:has-text('Oszd meg a mappát')").waitFor();
      settled(page, "#recipe-folder");
      assertThat(page.locator("dialog[role=alertdialog][open]").count()).isZero();
      shot(page, device, "not-connected-dark");
    }
  }

  /**
   * Every button and field of the card is at least 44 px tall, so it can be pressed with a thumb.
   * Hidden controls (a closed dialog) are skipped.
   */
  private static void touchTargetsAreAtLeast44(Page page, String device) {
    for (Locator control : page.locator("#recipe-folder button, #recipe-folder input").all()) {
      if (control.isVisible()) {
        assertThat(control.boundingBox().height)
            .as("a control of the recipe folder card on %s", device)
            .isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
      }
    }
    assertThat(
            (Boolean)
                page.evaluate(
                    "document.documentElement.scrollWidth <= document.documentElement.clientWidth"))
        .as("no horizontal scrolling on %s", device)
        .isTrue();
  }

  /**
   * Waits until htmx has loaded content and finished settling it. htmx attaches the listeners of
   * new content a few milliseconds after the swap, so clicking straight away would be lost.
   */
  private static void settled(Page page, String selector) {
    page.locator(selector).waitFor();
    page.waitForFunction(
        "() => document.querySelector('.htmx-added, .htmx-settling, .htmx-swapping') === null");
  }

  private static void shot(Page page, String device, String state) {
    // The buttons fade their background, so wait for the colours to settle before the picture.
    page.waitForTimeout(400);
    page.screenshot(
        new Page.ScreenshotOptions()
            .setPath(
                Path.of(
                    "build", "e2e-screenshots", "recipe-folder-" + state + "-" + device + ".png")));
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
