package hu.lasterbergamot.mealmagician.recipes;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipeIndex;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The recipes page ({@code GET /recipes}) against the fake Drive, in Hungarian: the join of the
 * folder's files with the meals that use them, the filter, the empty states, Drive trouble and the
 * Meals | Recipes switch.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-drive"})
class RecipesPageTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();

  @Autowired private MockMvc mvc;
  @Autowired private RecipeService recipes;
  @Autowired private RecipeIndex index;
  @Autowired private MealService meals;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private DriveGateway drive;

  private long owner;
  private long household;

  private void ownerWithAFolder(String folder) {
    String name = "page" + SEQUENCE.incrementAndGet();
    owner = HouseholdTestSupport.insertUser(jdbc, name);
    household = households.create(owner, name).id();
    if (folder != null) {
      recipes.connect(owner, name + "@example.com", household, folder);
    }
  }

  private long memberOfTheHousehold() {
    long member = HouseholdTestSupport.insertUser(jdbc, "member" + SEQUENCE.incrementAndGet());
    jdbc.update(
        "insert into membership (household_id, user_id, role, joined_at) values (?, ?, 'MEMBER', now())",
        household,
        member);
    return member;
  }

  /** Links a file to a new meal of the household and returns the meal's id. */
  private long mealWith(String mealName, String fileId, String fileName) {
    long meal = meals.quickAdd(owner, household, mealName).id();
    meals.addRecipe(owner, household, meal, new RecipeFile(fileId, fileName, "application/pdf"));
    return meal;
  }

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  private String page(long user, String query) throws Exception {
    return mvc.perform(get("/recipes" + query).with(signedInAs(user)))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /** The markup of one file's card, from its name to the end of the card. */
  private static String cardOf(String html, String name) {
    int at = html.indexOf(">" + name);
    assertThat(at).as("%s is on the page", name).isPositive();
    int start = html.lastIndexOf("<h2", at);
    int end = html.indexOf("</li>", html.indexOf("Étel létrehozása", start));
    return html.substring(start, end);
  }

  @Test
  void aLinkedFileShowsItsMealAndAnUnlinkedOneSaysSo() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    long stew = mealWith("Húslevesem", "fakefile-husleves", "Húsleves.pdf");

    String html = page(owner, "");

    assertThat(cardOf(html, "Húsleves.pdf"))
        .contains("href=\"/meals/" + stew + "\"")
        .contains("Húslevesem")
        .doesNotContain("Még egy ételhez sincs kapcsolva");
    assertThat(cardOf(html, "Lecsó"))
        .contains("Még egy ételhez sincs kapcsolva")
        .doesNotContain("/meals/" + stew);
  }

  @Test
  void everyRowOpensTheFileInANewTabAndOffersToMakeAMeal() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    String card = cardOf(page(owner, ""), "Lecsó");

    assertThat(card)
        .contains("href=\"https://drive.google.com/open?id=fakefile-lecso\"")
        .contains("target=\"_blank\"")
        .contains("rel=\"noopener noreferrer\"")
        .contains("href=\"/meals/new?recipe=fakefile-lecso\"")
        .contains("aria-label=\"Étel létrehozása ebből: Lecsó\"");
  }

  @Test
  void theListIsInNameOrderAndShowsTheSubfolder() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    String html = page(owner, "");

    assertThat(html.indexOf(">Gulyásleves")).isLessThan(html.indexOf(">Húsleves.pdf"));
    assertThat(html.indexOf(">Húsleves.pdf")).isLessThan(html.indexOf(">Lecsó"));
    assertThat(cardOf(html, "nagyi_sutije.jpg")).contains("Sütemények");
  }

  @Test
  void theUnlinkedFilterHidesLinkedFilesAndCombinesWithTheSearch() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    mealWith("Húslevesem", "fakefile-husleves", "Húsleves.pdf");

    String unlinked = page(owner, "?unlinked=true");
    String unlinkedSoups = page(owner, "?unlinked=true&q=leves");

    assertThat(unlinked)
        .doesNotContain(">Húsleves.pdf")
        .contains(">Lecsó")
        .contains(">Gulyásleves");
    assertThat(unlinkedSoups)
        .doesNotContain(">Húsleves.pdf")
        .doesNotContain(">Lecsó")
        .contains(">Gulyásleves")
        .contains("name=\"unlinked\" value=\"true\"")
        .contains("aria-pressed=\"true\"");
  }

  @Test
  void aFileUsedOnlyByAnArchivedMealCountsAsLinked() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    long old = mealWith("Régi leves", "fakefile-husleves", "Húsleves.pdf");
    meals.archive(owner, household, old);

    String all = page(owner, "");
    String unlinked = page(owner, "?unlinked=true");

    assertThat(cardOf(all, "Húsleves.pdf")).contains("Régi leves").contains("archivált");
    assertThat(unlinked).doesNotContain(">Húsleves.pdf");
  }

  @Test
  void aSearchFindsFilesByNameAndByTheirText() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    String byName = page(owner, "?q=lecs");
    String byText = page(owner, "?q=tejfol");

    assertThat(byName).contains(">Lecsó").doesNotContain(">Húsleves.pdf");
    assertThat(byText).contains(">Rakott krumpli").contains("a fájl szövegében találtam");
  }

  @Test
  void theHtmxRequestGetsOnlyTheListAndVaryHeader() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    var response =
        mvc.perform(
                get("/recipes")
                    .param("q", "lecs")
                    .with(signedInAs(owner))
                    .header("HX-Request", "true"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();

    assertThat(response.getContentAsString())
        .contains("id=\"recipes-state\"")
        .contains(">Lecsó")
        .doesNotContain("<html");
    assertThat(response.getHeaders("Vary")).contains("HX-Request");
  }

  @Test
  void anotherHouseholdsFolderAndMealsAreNeverShown() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    mealWith("Alfa leves", "fakefile-husleves", "Húsleves.pdf");
    long mine = owner;
    ownerWithAFolder(FakeDriveGateway.BRAVO);
    mealWith("Bravo tészta", "fakefile-lasagne", "Lasagne.pdf");
    long other = owner;

    String html = page(other, "");

    assertThat(html).contains(">Lasagne.pdf").contains("Bravo tészta");
    assertThat(html).doesNotContain("Húsleves.pdf").doesNotContain("Alfa leves");
    assertThat(page(mine, "")).doesNotContain("Lasagne.pdf").doesNotContain("Bravo tészta");
  }

  @Test
  void aMemberSeesTheFilesToo() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    assertThat(page(memberOfTheHousehold(), "")).contains(">Lecsó");
  }

  @Test
  void withNoFolderTheOwnerIsToldWhereToConnectIt() throws Exception {
    ownerWithAFolder(null);

    String html = page(owner, "");

    assertThat(html)
        .contains("Még nincs receptmappa")
        .contains("a Háztartás oldalon")
        .contains("Háztartás megnyitása")
        .doesNotContain("id=\"recipes-q\"");
  }

  @Test
  void withNoFolderAMemberIsToldToAskTheOwner() throws Exception {
    ownerWithAFolder(null);

    String html = page(memberOfTheHousehold(), "");

    assertThat(html)
        .contains("Még nincs receptmappa")
        .contains("Kérd meg rá")
        .doesNotContain("Háztartás megnyitása");
  }

  @Test
  void anEmptyFolderHasItsOwnState() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    // A freshly shared folder shows no files for a few minutes; the fake Drive lists none.
    doReturn(List.of()).when(drive).children(any());
    index.drop(household);

    String html = page(owner, "");

    assertThat(html).contains("Üres a receptmappa").doesNotContain("id=\"recipes-q\"");
  }

  @Test
  void whenEveryFileIsLinkedTheUnlinkedFilterSaysSo() throws Exception {
    ownerWithAFolder(FakeDriveGateway.BRAVO);
    for (var hit : recipes.list(owner, household)) {
      meals.addRecipe(
          owner,
          household,
          meals.quickAdd(owner, household, "Étel " + hit.file().fileId()).id(),
          hit.file());
    }

    String html = page(owner, "?unlinked=true");

    assertThat(html).contains("Minden fájlhoz tartozik étel").contains("aria-pressed=\"true\"");
  }

  @Test
  void aSearchWithNoMatchOffersToClearTheFilters() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    String html = page(owner, "?q=zzzzzz");
    String withTheSwitch = page(owner, "?q=zzzzzz&unlinked=true");

    assertThat(withTheSwitch).contains("Nincs találat").doesNotContain("Minden fájlhoz");

    assertThat(html)
        .contains("Nincs találat")
        .contains("Szűrők törlése")
        .contains("id=\"recipes-q\"");
  }

  @Test
  void aDriveThatDoesNotAnswerAndNoOlderListIsSaidPlainly() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("x", null)).when(drive).children(any());

    String listed = page(owner, "");
    String searched = page(owner, "?q=leves");

    assertThat(listed).contains("A Google Drive nem érhető el").doesNotContain("Nincs találat");
    assertThat(searched).contains("A Google Drive nem érhető el").doesNotContain("Nincs találat");
  }

  @Test
  void whenDriveStopsAnsweringTheLastKnownListStaysWithANotice() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    page(owner, "");
    index.expire(household);
    doThrow(new RecipesUnavailableException("x", null)).when(drive).children(any());

    String html = page(owner, "");

    assertThat(html).contains("Lehet, hogy nem a legfrissebb lista").contains(">Lecsó");
  }

  @Test
  void aFailedTextSearchKeepsTheNameMatchesAndSaysSo() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("x", null)).when(drive).textMatches(any());

    String html = page(owner, "?q=leves");

    assertThat(html).contains("Csak a fájlnevekben kerestem").contains(">Húsleves.pdf");
  }

  @Test
  void theMealsPageHasTheSwitchAndTheRecipesPageLightsTheMealsTab() throws Exception {
    ownerWithAFolder(FakeDriveGateway.ALPHA);

    String meals =
        mvc.perform(get("/meals").with(signedInAs(owner)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String recipesPage = page(owner, "");

    assertThat(meals).contains("aria-label=\"Ételek és receptek\"").contains("href=\"/recipes\"");
    assertThat(recipesPage)
        .contains("aria-label=\"Ételek és receptek\"")
        .contains("href=\"/recipes\" aria-current=\"page\"");
    assertThat(meals).contains("href=\"/meals\" aria-current=\"page\"");
  }

  @Test
  void aPersonInNoHouseholdGetsNotFound() throws Exception {
    long loner = HouseholdTestSupport.insertUser(jdbc, "loner" + SEQUENCE.incrementAndGet());

    mvc.perform(get("/recipes").with(signedInAs(loner))).andExpect(status().isNotFound());
  }
}
