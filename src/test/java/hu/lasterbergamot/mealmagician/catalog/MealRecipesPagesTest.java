package hu.lasterbergamot.mealmagician.catalog;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Recipe files on the meal form and the meal page (#203), through the whole stack with the fake
 * Drive. Anna owns a household that connected {@code fakefolder-alpha}; Bela owns another one that
 * connected {@code fakefolder-bravo}, so each can show that the other's files are refused. Texts
 * are the Hungarian ones.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-drive"})
class MealRecipesPagesTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();
  private static final RecipeFile STEW =
      new RecipeFile("fakefile-husleves", "Húsleves.pdf", "application/pdf");

  @Autowired private MockMvc mvc;
  @Autowired private MealService meals;
  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private DriveGateway drive;
  @MockitoSpyBean private MealService spiedMeals;

  private long anna;
  private long bela;
  private long annasHome;
  private long belasHome;

  @BeforeEach
  void twoHouseholdsWithTheirOwnFolders() {
    String id = "recipes" + SEQUENCE.incrementAndGet();
    anna = HouseholdTestSupport.insertUser(jdbc, id + "-anna");
    bela = HouseholdTestSupport.insertUser(jdbc, id + "-bela");
    annasHome = households.create(anna, id + " Annas").id();
    belasHome = households.create(bela, id + " Belas").id();
    recipes.connect(anna, id + "-anna@example.com", annasHome, FakeDriveGateway.ALPHA);
    recipes.connect(bela, id + "-bela@example.com", belasHome, FakeDriveGateway.BRAVO);
  }

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  private ResultActions as(long user, MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.with(signedInAs(user)).with(csrf()).header("HX-Request", "true"));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  private MealView stew() {
    MealView meal = meals.quickAdd(anna, annasHome, "Gulyásleves " + SEQUENCE.incrementAndGet());
    return meals.addRecipe(anna, annasHome, meal.id(), STEW);
  }

  private static List<String> ids(MealView meal) {
    return meal.recipes().stream().map(RecipeFile::fileId).toList();
  }

  // ---- the form -------------------------------------------------------------------------------

  @Test
  void theFormHasAStrictRecipePickerUnderTheNameAndTheIngredientPickerStaysOpenToNewText()
      throws Exception {
    String html = body(as(anna, get("/meals/new")).andExpect(status().isOk()));

    assertThat(html)
        .contains("id=\"meal-recipes\"")
        .contains("name=\"recipes\"")
        .contains("hx-get=\"/recipes/options\"")
        .contains("hx-include=\"this, #meal-name\"");
    assertThat(html.indexOf("id=\"meal-recipes\"")).isGreaterThan(html.indexOf("id=\"meal-name\""));
    // Only the recipe picker is strict; the ingredient picker still lets typed text become a chip.
    assertThat(html.split("data-strict=\"true\"", -1)).hasSize(2);
    assertThat(html).contains("hx-include=\"this\"");
  }

  @Test
  void aCreatedMealStoresTheChosenFilesInTheOrderTheyWereAdded() throws Exception {
    as(
            anna,
            post("/meals")
                .param("name", "Két recept")
                .param("recipes", "fakefile-lecso")
                .param("recipes", "fakefile-husleves"))
        .andExpect(status().isOk())
        .andExpect(header().string("HX-Redirect", "/meals"));

    MealView saved =
        meals.search(anna, annasHome, new MealSearch("Két recept", null, null, false)).get(0);
    assertThat(ids(saved)).containsExactly("fakefile-lecso", "fakefile-husleves");
    assertThat(saved.recipes().get(0).name()).isEqualTo("Lecsó");
  }

  @Test
  void aFileOutsideTheHouseholdsFolderIsRefusedAndNothingIsStored() throws Exception {
    String html =
        body(
            as(
                    anna,
                    post("/meals")
                        .param("name", "Idegen")
                        .param("recipes", "fakefile-husleves")
                        .param("recipes", "fakefile-lasagne"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(html)
        .contains("Az egyik receptfájl nincs a receptmappádban")
        .contains("Ismeretlen fájl");
    assertThat(meals.search(anna, annasHome, new MealSearch("Idegen", null, null, false)))
        .isEmpty();
  }

  @Test
  void aRefusedEditKeepsTheLinkedFilesWithTheirNames() throws Exception {
    MealView meal = stew();

    String html =
        body(
            as(
                    anna,
                    post("/meals/" + meal.id())
                        .param("version", String.valueOf(meal.version()))
                        .param("name", meal.name())
                        .param("recipes", "fakefile-husleves")
                        .param("recipes", "fakefile-lasagne"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(html).contains("Húsleves.pdf").contains("Ismeretlen fájl");
    assertThat(ids(meals.find(anna, annasHome, meal.id()))).containsExactly("fakefile-husleves");
  }

  @Test
  void anotherFieldBeingWrongKeepsTheNewChipWithItsName() throws Exception {
    String html =
        body(
            as(anna, post("/meals").param("name", "").param("recipes", "fakefile-lecso"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(html)
        .contains("Adj nevet az ételnek")
        .contains("Lecsó")
        .doesNotContain("Ismeretlen fájl");
  }

  @Test
  void theSameIdTwiceIsOneChip() throws Exception {
    as(
            anna,
            post("/meals")
                .param("name", "Dupla")
                .param("recipes", "fakefile-lecso")
                .param("recipes", "fakefile-lecso"))
        .andExpect(status().isOk());

    assertThat(
            meals
                .search(anna, annasHome, new MealSearch("Dupla", null, null, false))
                .get(0)
                .recipes())
        .hasSize(1);
  }

  @Test
  void savingWorksWhileDriveIsDownAsLongAsNoNewFileWasAdded() throws Exception {
    MealView meal = stew();
    doThrow(new RecipesUnavailableException("down", null)).when(drive).children(any());

    as(
            anna,
            post("/meals/" + meal.id())
                .param("version", String.valueOf(meal.version()))
                .param("name", "Új név")
                .param("recipes", "fakefile-husleves"))
        .andExpect(status().isOk())
        .andExpect(header().string("HX-Redirect", "/meals/" + meal.id()));

    MealView saved = meals.find(anna, annasHome, meal.id());
    assertThat(saved.name()).isEqualTo("Új név");
    assertThat(ids(saved)).containsExactly("fakefile-husleves");
  }

  @Test
  void aNewFileWhileDriveIsDownIsRefusedWithATryLaterMessage() throws Exception {
    MealView meal = stew();
    doThrow(new RecipesUnavailableException("down", null)).when(drive).children(any());

    String html =
        body(
            as(
                    anna,
                    post("/meals/" + meal.id())
                        .param("version", String.valueOf(meal.version()))
                        .param("name", meal.name())
                        .param("recipes", "fakefile-husleves")
                        .param("recipes", "fakefile-lecso"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(html).contains("Húsleves.pdf");
  }

  @Test
  void aFormOpenedBeforeTheMealPageChangedTheFilesIsRefusedWith409AndKeepsItsChips()
      throws Exception {
    MealView meal = stew();
    long openedAt = meal.version();
    meals.addRecipe(
        anna, annasHome, meal.id(), new RecipeFile("fakefile-lecso", "Lecsó", "text/plain"));

    String html =
        body(
            as(
                    anna,
                    post("/meals/" + meal.id())
                        .param("version", String.valueOf(openedAt))
                        .param("name", meal.name())
                        .param("recipes", "fakefile-husleves"))
                .andExpect(status().isConflict()));

    assertThat(html).contains("Valaki más módosította").contains("Húsleves.pdf");
    assertThat(ids(meals.find(anna, annasHome, meal.id())))
        .containsExactly("fakefile-husleves", "fakefile-lecso");
  }

  @Test
  void anotherHouseholdsMealIsStillA404OnTheEditForm() throws Exception {
    MealView meal = stew();

    as(bela, post("/meals/" + meal.id()).param("name", "x").param("recipes", "fakefile-lasagne"))
        .andExpect(status().isNotFound());
  }

  @Test
  void aNewMealCanStartFromAFileWithItsNameFilledIn() throws Exception {
    String html =
        body(
            as(anna, get("/meals/new").param("recipe", "fakefile-gulyasleves"))
                .andExpect(status().isOk()));

    assertThat(html)
        .contains("value=\"Gulyásleves\"")
        .contains("name=\"recipes\" value=\"fakefile-gulyasleves\"");
  }

  @Test
  void anUnknownOrForeignOrMalformedFileOpensTheEmptyForm() throws Exception {
    for (String recipe : List.of("fakefile-lasagne", "no-such-file-at-all", "bad id!")) {
      String html =
          body(as(anna, get("/meals/new").param("recipe", recipe)).andExpect(status().isOk()));

      assertThat(html)
          .as(recipe)
          .doesNotContain("name=\"recipes\" value=\"fakefile-")
          .contains("id=\"meal-recipes\"");
    }
  }

  @Test
  void aFileFromADriveThatDoesNotAnswerOpensTheEmptyForm() throws Exception {
    doThrow(new RecipesUnavailableException("down", null)).when(drive).children(any());

    String html =
        body(
            as(anna, get("/meals/new").param("recipe", "fakefile-lecso"))
                .andExpect(status().isOk()));

    assertThat(html).doesNotContain("name=\"recipes\" value=\"fakefile-");
  }

  // ---- the meal page --------------------------------------------------------------------------

  @Test
  void theMealPageListsTheFilesWithSafeLinksAnAddButtonAndTheCheckLoader() throws Exception {
    MealView meal = stew();

    String html = body(as(anna, get("/meals/" + meal.id())).andExpect(status().isOk()));

    assertThat(html)
        .contains("id=\"recipes\"")
        .contains("href=\"https://drive.google.com/open?id=fakefile-husleves\"")
        .contains("rel=\"noopener noreferrer\"")
        .contains("Húsleves.pdf")
        .contains("id=\"recipe-state-fakefile-husleves\"")
        .contains("Recept hozzáadása")
        .contains("id=\"recipe-sheet\"")
        .contains("hx-get=\"/recipes/check?meal=" + meal.id() + "\"")
        .contains("hx-post=\"/meals/" + meal.id() + "/recipes/fakefile-husleves/remove\"");
  }

  @Test
  void aMealWithoutFilesHasTheCardButNoCheck() throws Exception {
    MealView meal = meals.quickAdd(anna, annasHome, "Üres");

    String html = body(as(anna, get("/meals/" + meal.id())).andExpect(status().isOk()));

    assertThat(html)
        .contains("Ehhez az ételhez még nincs receptfájl csatolva")
        .doesNotContain("/recipes/check");
  }

  @Test
  void aMealWithTenFilesHasNoAddButtonAndSaysWhy() throws Exception {
    MealView meal = meals.quickAdd(anna, annasHome, "Tíz");
    IntStream.range(0, 10)
        .forEach(i ->
            meals.addRecipe(
                anna,
                annasHome,
                meal.id(),
                new RecipeFile("some-file-id-" + i, "Fájl " + i, "image/png")));

    String html = body(as(anna, get("/meals/" + meal.id())).andExpect(status().isOk()));

    assertThat(html).doesNotContain("id=\"recipe-sheet\"").contains("legfeljebb 10 receptfájl");
  }

  @Test
  void aChosenFileIsLinkedAtOnceAndTheCardAnswersWithTheNewList() throws Exception {
    MealView meal = meals.quickAdd(anna, annasHome, "Gulyás");

    String html =
        body(
            as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-gulyasleves"))
                .andExpect(status().isOk()));

    assertThat(html).contains("id=\"recipes\"").contains("Gulyásleves");
    assertThat(ids(meals.find(anna, annasHome, meal.id()))).containsExactly("fakefile-gulyasleves");
  }

  @Test
  void aFileFromTheOtherHouseholdsFolderIsA422AndNothingIsStored() throws Exception {
    MealView meal = meals.quickAdd(anna, annasHome, "Gulyás");

    String html =
        body(
            as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-lasagne"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(html).contains("nincs a receptmappádban");
    assertThat(meals.find(anna, annasHome, meal.id()).recipes()).isEmpty();
  }

  @Test
  void textThatIsNotAFileIdIsA422() throws Exception {
    MealView meal = meals.quickAdd(anna, annasHome, "Gulyás");

    as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "Gulyásleves"))
        .andExpect(status().isUnprocessableContent());
    as(anna, post("/meals/" + meal.id() + "/recipes")).andExpect(status().isUnprocessableContent());
  }

  @Test
  void aNewFileWhileDriveIsDownIsA422ButTheListStays() throws Exception {
    MealView meal = stew();
    doThrow(new RecipesUnavailableException("down", null)).when(drive).children(any());

    String html =
        body(
            as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-lecso"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(html).contains("Húsleves.pdf").contains("nem érhető el");
  }

  @Test
  void theEleventhFileIsA422() throws Exception {
    MealView meal = meals.quickAdd(anna, annasHome, "Tíz");
    IntStream.range(0, 10)
        .forEach(i ->
            meals.addRecipe(
                anna,
                annasHome,
                meal.id(),
                new RecipeFile("some-file-id-" + i, "Fájl " + i, "image/png")));

    as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-lecso"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void aFileAlreadyLinkedIsNotLinkedTwice() throws Exception {
    MealView meal = stew();

    as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-husleves"))
        .andExpect(status().isOk());

    assertThat(meals.find(anna, annasHome, meal.id()).recipes()).hasSize(1);
  }

  @Test
  void aMealOfAnotherHouseholdIsA404ForBothRoutes() throws Exception {
    MealView meal = stew();

    as(bela, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-lasagne"))
        .andExpect(status().isNotFound());
    as(bela, post("/meals/" + meal.id() + "/recipes/fakefile-husleves/remove"))
        .andExpect(status().isNotFound());
    assertThat(ids(meals.find(anna, annasHome, meal.id()))).containsExactly("fakefile-husleves");
  }

  @Test
  void removingAFileUnlinksItAndRemovingItAgainIsHarmless() throws Exception {
    MealView meal = stew();

    String first =
        body(
            as(anna, post("/meals/" + meal.id() + "/recipes/fakefile-husleves/remove"))
                .andExpect(status().isOk()));
    String again =
        body(
            as(anna, post("/meals/" + meal.id() + "/recipes/fakefile-husleves/remove"))
                .andExpect(status().isOk()));

    assertThat(first).contains("id=\"recipes\"").doesNotContain("Húsleves.pdf");
    assertThat(again).doesNotContain("Húsleves.pdf");
    assertThat(meals.find(anna, annasHome, meal.id()).recipes()).isEmpty();
  }

  @Test
  void aClashWhileAddingIsA409WithTheCurrentListAndAReloadLink() throws Exception {
    MealView meal = stew();
    doThrow(new OptimisticLockingFailureException("clash"))
        .when(spiedMeals)
        .addRecipe(anyLong(), anyLong(), anyLong(), any());

    String html =
        body(
            as(anna, post("/meals/" + meal.id() + "/recipes").param("file", "fakefile-lecso"))
                .andExpect(status().isConflict()));

    assertThat(html)
        .contains("Valaki más módosította")
        .contains("Húsleves.pdf")
        .contains("href=\"/meals/" + meal.id() + "\"");
  }

  @Test
  void aClashWhileRemovingIsA409() throws Exception {
    MealView meal = stew();
    doThrow(new OptimisticLockingFailureException("clash"))
        .when(spiedMeals)
        .removeRecipe(anyLong(), anyLong(), anyLong(), any());

    as(anna, post("/meals/" + meal.id() + "/recipes/fakefile-husleves/remove"))
        .andExpect(status().isConflict());
  }

  // ---- the check ------------------------------------------------------------------------------

  @Test
  void aFileThatIsStillInTheFolderIsNotFlagged() throws Exception {
    MealView meal = stew();

    String html =
        body(
            as(anna, get("/recipes/check").param("meal", String.valueOf(meal.id())))
                .andExpect(status().isOk()));

    assertThat(html).isBlank();
  }

  @Test
  void aFileThatLeftTheFolderIsFlaggedOutOfBand() throws Exception {
    MealView meal = stew();
    // The household moves to another folder: Húsleves.pdf is no longer in the list.
    recipes.disconnect(bela, belasHome);
    recipes.connect(anna, "anna@example.com", annasHome, FakeDriveGateway.BRAVO);

    String html =
        body(
            as(anna, get("/recipes/check").param("meal", String.valueOf(meal.id())))
                .andExpect(status().isOk()));

    assertThat(html)
        .contains("id=\"recipe-state-fakefile-husleves\"")
        .contains("hx-swap-oob=\"true\"")
        .contains("Nincs a mappában")
        .doesNotContain("recipes-note");
  }

  @Test
  void aDriveThatDoesNotAnswerFlagsNothingAndSaysItCouldNotCheck() throws Exception {
    MealView meal = stew();
    doThrow(new RecipesUnavailableException("down", null)).when(drive).children(any());

    String html =
        body(
            as(anna, get("/recipes/check").param("meal", String.valueOf(meal.id())))
                .andExpect(status().isOk()));

    assertThat(html)
        .contains("id=\"recipes-note\"")
        .contains("nem sikerült megnézni")
        .doesNotContain("recipe-state-");
  }

  @Test
  void theCheckOfAnotherHouseholdsMealIsA404() throws Exception {
    MealView meal = stew();

    as(bela, get("/recipes/check").param("meal", String.valueOf(meal.id())))
        .andExpect(status().isNotFound());
  }

  @Test
  void theCheckNeedsAMeal() throws Exception {
    as(anna, get("/recipes/check")).andExpect(status().isBadRequest());
  }
}
