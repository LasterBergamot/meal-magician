package hu.lasterbergamot.mealmagician.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Recipe files on the meal form and the meal page (issue #203) in a phone-sized and a desktop-sized
 * window, against the fake Drive: connect {@code fakefolder-alpha}, pick files on the form (a
 * search, the keyboard, text that matches no file adds nothing), save, see the card on the meal
 * page, add one file from the sheet by click and one by keyboard, remove one behind its confirm,
 * then show what happens when the folder is gone (a quiet note) or has other files (a "not in the
 * folder" badge), and start a meal from a file. Screenshots in both themes go to {@code
 * build/e2e-screenshots}. The labels are the Hungarian ones, the app's default language.
 *
 * <p>A folder belongs to one household, so the test disconnects at the end, also when it fails.
 */
class RecipePickerE2ETest {

  private static final String BASE_URL =
      System.getProperty("e2e.baseUrl", "http://localhost:18080");
  private static final Path SCREENSHOTS = Path.of("build", "e2e-screenshots");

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
  void aMemberFindsLinksAndRemovesRecipesAndSeesWhenAFileIsGone(
      String device, int width, int height) throws IOException {
    try (BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, height))) {
      Page page = context.newPage();
      signIn(page);
      createHousehold(page, "E2E receptek " + device + " " + System.nanoTime());
      connectFolder(page, "fakefolder-alpha");
      try {
        pickOnTheForm(page, device, width);
        String mealUrl = saveAndOpenTheMeal(page);
        addFromTheSheet(page, device);
        removeBehindTheConfirm(page);
        theFolderChanges(page, device, mealUrl);
        startFromAFile(page);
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

  /** The form: suggestions before typing, search, the keyboard, and nothing can be invented. */
  private static void pickOnTheForm(Page page, String device, int width) throws IOException {
    page.navigate(BASE_URL + "/meals/new");
    page.locator("#meal-form").waitFor();
    page.locator("#meal-name").fill("Gulyásleves");

    Locator input = page.locator("#meal-recipes");
    Locator list = page.locator("#meal-recipes-listbox");
    Locator chips = page.locator("ul[aria-label='Kiválasztott receptfájlok'] li[data-chip]");

    // Open: the files that look like the meal's name are suggested before anything is typed.
    input.click();
    list.locator("[role=option][data-value='fakefile-gulyasleves']").waitFor();
    assertThat(input.getAttribute("aria-expanded")).isEqualTo("true");
    assertThat(list.boundingBox().x + list.boundingBox().width).isLessThanOrEqualTo(width);
    assertThat(list.locator("[role=option]").first().boundingBox().height)
        .isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    shots(page, device, "form-open");

    // Text that matches no file cannot be added, with Enter or otherwise, and Enter does not save.
    input.pressSequentially("zzzzzz");
    list.locator("[role=presentation]").waitFor();
    input.press("Enter");
    assertThat(chips.count()).isZero();
    assertThat(page.url()).endsWith("/meals/new");
    assertThat(list.locator("[role=option]").count()).isZero();
    input.fill("");

    // Choosing a row with the mouse makes a chip with the file's name; the id is what is posted.
    list.locator("[role=option][data-value='fakefile-gulyasleves']").click();
    assertThat(chips.count()).isEqualTo(1);
    assertThat(chips.first().textContent()).contains("Gulyásleves");
    assertThat(page.locator("input[type=hidden][name=recipes]").first().inputValue())
        .isEqualTo("fakefile-gulyasleves");

    // A search without accents; the keyboard picks the highlighted row.
    input.pressSequentially("lecs");
    list.locator("[role=option][data-value='fakefile-lecso']").waitFor();
    input.press("ArrowDown");
    input.press("Enter");
    assertThat(chips.count()).isEqualTo(2);

    // Typing a listed name exactly and pressing Enter picks that file (strict, never invented).
    input.pressSequentially("Húsleves.pdf");
    list.locator("[role=option][data-value='fakefile-husleves']").waitFor();
    input.press("Enter");
    assertThat(chips.count()).isEqualTo(3);
    input.press("Backspace");
    assertThat(chips.count()).isEqualTo(2);

    Locator remove = chips.last().locator("button");
    assertThat(remove.getAttribute("aria-label")).isEqualTo("Lecsó eltávolítása");
    assertThat(remove.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    input.press("Escape");
    shots(page, device, "form-chips");
  }

  /** Saves the form and opens the meal's page; returns the meal's address. */
  private static String saveAndOpenTheMeal(Page page) {
    page.locator("#meal-form button[type=submit]").click();
    page.waitForURL(url -> URI.create(url).getPath().equals("/meals"));
    page.locator("#meal-results a:has-text('Gulyásleves')").first().click();
    page.waitForURL(url -> URI.create(url).getPath().matches("/meals/\\d+"));
    Locator names = page.locator("#recipes ul[aria-label='Az étel receptfájljai'] li a");
    names.first().waitFor();
    assertThat(names.allTextContents().stream().map(String::strip))
        .containsExactly("Gulyásleves (új lapon nyílik meg)", "Lecsó (új lapon nyílik meg)");
    assertThat(names.first().getAttribute("href"))
        .isEqualTo("https://drive.google.com/open?id=fakefile-gulyasleves");
    assertThat(names.first().getAttribute("rel")).isEqualTo("noopener noreferrer");
    return page.url();
  }

  /** The sheet: one file by click, one by keyboard; the card answers and the sheet is gone. */
  private static void addFromTheSheet(Page page, String device) throws IOException {
    Locator items = page.locator("#recipes ul[aria-label='Az étel receptfájljai'] > li");
    Locator open = page.locator("#recipes button:has-text('Recept hozzáadása')");
    assertThat(open.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    open.click();
    page.locator("#recipe-sheet[open]").waitFor();
    Locator list = page.locator("#recipe-sheet-listbox");
    list.locator("[role=option]").first().waitFor();
    Locator search = page.locator("#recipe-sheet-q");
    search.pressSequentially("nagyi");
    Locator row = list.locator("[role=option][data-value='fakefile-nagyisutije']");
    row.waitFor();
    assertThat(list.locator("[role=option]").count()).isEqualTo(1);
    assertThat(row.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    shots(page, device, "sheet");
    row.click();
    page.locator("#recipe-sheet[open]").waitFor(detached());
    items.nth(2).waitFor();
    assertThat(items.count()).isEqualTo(3);
    assertThat(items.nth(2).textContent()).contains("nagyi_sutije.jpg");

    // Keyboard: the text match is found inside the file ("in the text"), ArrowDown and Enter link
    // it.
    page.locator("#recipes button:has-text('Recept hozzáadása')").click();
    page.locator("#recipe-sheet[open]").waitFor();
    page.locator("#recipe-sheet-q").pressSequentially("tejfol");
    list = page.locator("#recipe-sheet-listbox");
    list.locator("[role=option][data-value='fakefile-rakottkrumpli']").waitFor();
    // Enter with no highlighted row and unmatched text does nothing: the sheet stays open.
    page.locator("#recipe-sheet-q").press("Enter");
    assertThat(page.locator("#recipe-sheet[open]").count()).isEqualTo(1);
    page.locator("#recipe-sheet-q").press("ArrowDown");
    page.locator("#recipe-sheet-q").press("Enter");
    page.locator("#recipe-sheet[open]").waitFor(detached());
    items.nth(3).waitFor();
    assertThat(items.count()).isEqualTo(4);
    shots(page, device, "meal-recipes");
  }

  /** Removing asks first; the confirm names the file and the list answers without it. */
  private static void removeBehindTheConfirm(Page page) {
    Locator items = page.locator("#recipes ul[aria-label='Az étel receptfájljai'] > li");
    Locator remove = page.locator("#recipes button:has-text('Receptfájl eltávolítása: Lecsó')");
    assertThat(remove.boundingBox().width).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    assertThat(remove.boundingBox().height).isGreaterThanOrEqualTo(TouchTargets.MIN_PX);
    remove.click();
    Locator confirm = page.locator("dialog[role=alertdialog][open]");
    confirm.waitFor();
    assertThat(confirm.textContent()).contains("Lecsó").contains("Google Drive-ban marad");
    confirm.locator("button:has-text('Igen, leveszem')").click();
    page.locator("dialog[role=alertdialog][open]").waitFor(detached());
    page.locator("#recipes li:has-text('Lecsó')").waitFor(detached());
    assertThat(items.count()).isEqualTo(3);
  }

  /**
   * No folder: a quiet note, nothing flagged. Another folder: the files are "not in the folder".
   */
  private static void theFolderChanges(Page page, String device, String mealUrl)
      throws IOException {
    disconnectFolder(page);
    page.navigate(mealUrl);
    page.locator("#recipes-note:has-text('nem sikerült megnézni')").waitFor();
    assertThat(page.locator("#recipes").textContent()).doesNotContain("Nincs a mappában");
    shots(page, device, "unchecked");

    connectFolder(page, "fakefolder-bravo");
    page.navigate(mealUrl);
    page.locator("#recipes li:has-text('Gulyásleves') >> text=Nincs a mappában").waitFor();
    assertThat(page.locator("#recipes >> text=Nincs a mappában").count()).isEqualTo(3);
    assertThat(page.locator("#recipes-note").textContent()).isBlank();
    shots(page, device, "missing");
  }

  /** A meal can start from a file; an unknown file opens the empty form. */
  private static void startFromAFile(Page page) {
    page.navigate(BASE_URL + "/meals/new?recipe=fakefile-lasagne");
    page.locator("#meal-form").waitFor();
    assertThat(page.locator("#meal-name").inputValue()).isEqualTo("Lasagne");
    assertThat(page.locator("input[type=hidden][name=recipes]").first().inputValue())
        .isEqualTo("fakefile-lasagne");
    assertThat(page.locator("li[data-chip]").first().textContent()).contains("Lasagne.pdf");

    page.navigate(BASE_URL + "/meals/new?recipe=fakefile-nincs-ilyen");
    page.locator("#meal-form").waitFor();
    assertThat(page.locator("#meal-name").inputValue()).isEmpty();
    assertThat(page.locator("li[data-chip]").count()).isZero();
  }

  private static Locator.WaitForOptions detached() {
    return new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED);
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

  /** A screenshot of the page in both themes; the theme is switched without a reload. */
  private static void shots(Page page, String device, String name) throws IOException {
    Files.createDirectories(SCREENSHOTS);
    for (String theme : List.of("light", "dark")) {
      page.evaluate("theme => { document.documentElement.dataset.theme = theme; }", theme);
      page.waitForTimeout(400);
      page.screenshot(
          new Page.ScreenshotOptions()
              .setPath(
                  SCREENSHOTS.resolve(
                      "recipe-picker-" + name + "-" + device + "-" + theme + ".png")));
    }
    page.evaluate("() => { document.documentElement.dataset.theme = 'light'; }");
  }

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
