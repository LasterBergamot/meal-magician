package hu.lasterbergamot.mealmagician.assistant.internal;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException;
import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException.Reason;
import hu.lasterbergamot.mealmagician.catalog.MealSearch;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.OccasionType;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.planning.OccasionDetails;
import hu.lasterbergamot.mealmagician.planning.OccasionService;
import hu.lasterbergamot.mealmagician.planning.PlanningService;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The assistant's pages with recipe files that have no meal yet (#229): the draft's recipe card and
 * the number of meals accepting makes, the dashed rows of the pick sheet and the occasion's menu,
 * and what a person sees when a recipe cannot be used. The rules are in {@link DraftRecipesTest}.
 * Not transactional: the model answers on another thread and must see the data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-ai", "fake-drive"})
class AssistantRecipePagesTest {

  private static final String WEEK = "2020-W20";
  private static final LocalDate MONDAY = LocalDate.of(2020, 5, 11);
  private static final String LINK = "https://drive.google.com/open?id=fakefile-";

  @Autowired private MockMvc mvc;
  @Autowired private HouseholdService households;
  @Autowired private MealService meals;
  @Autowired private PlanningService planning;
  @Autowired private OccasionService occasions;
  @Autowired private RecipeService recipes;
  @Autowired private ScriptedChatModel model;
  @Autowired private JdbcTemplate jdbc;

  private long anna;
  private long home;

  @BeforeEach
  void aHouseholdWithAFolder() {
    model.reset();
    anna = HouseholdTestSupport.insertUser(jdbc, "rp-anna");
    home = households.create(anna, "Annas").id();
    recipes.connect(anna, "rp-anna@example.com", home, "fakefolder-alpha");
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from recipe_folder where household_id = ?", home);
    jdbc.update("delete from assistant_draft where household_id = ?", home);
    jdbc.update("delete from assistant_usage where household_id = ?", home);
    jdbc.update("delete from meal_slot where household_id = ?", home);
    jdbc.update(
        "delete from occasion_item where occasion_id in"
            + " (select id from occasion where household_id = ?)",
        home);
    jdbc.update("delete from household where id = ?", home);
    jdbc.update("delete from app_user where id = ?", anna);
  }

  private ResultActions asAnna(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.with(signedInAs(anna)).with(csrf()).header("HX-Request", "true"));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  private String recipeDraft() throws Exception {
    return body(
        asAnna(
                post("/assistant/drafts")
                    .param("week", WEEK)
                    .param("request", "legyen benne recept is"))
            .andExpect(status().isOk()));
  }

  private static String group(String pattern, String page) {
    Matcher match = Pattern.compile(pattern).matcher(page);
    assertThat(match.find()).as(pattern).isTrue();
    return match.group(1);
  }

  private static String draftId(String page) {
    return group("/assistant/drafts/(\\d+)/refine", page);
  }

  /** The recipe's item is the last card of the draft, after the made-up idea. */
  private static String recipeItem(String page) {
    return group("(?s).*/items/(\\d+)/idea", page);
  }

  private int mealCount() {
    return meals.search(anna, home, new MealSearch("", null, null, true)).size();
  }

  private void archiveTheMealOf(String fileId) {
    String name = "Régi " + fileId;
    long meal = meals.quickAdd(anna, home, name).id();
    meals.addRecipe(anna, home, meal, recipes.find(anna, home, List.of(fileId)).get(fileId));
    meals.archive(anna, home, meal);
  }

  @Test
  void theDraftShowsTheRecipeWithItsLinkAndSaysHowManyMealsAcceptingMakes() throws Exception {
    String page = recipeDraft();

    assertThat(page)
        .contains("Recept megnyitása")
        .contains(LINK)
        .contains("Receptből: 1")
        .contains("Receptből készülő új ételek: 1.")
        .doesNotContain("The model&#39;s own name")
        .doesNotContain("The model's own name");
    assertThat(mealCount()).isZero();

    asAnna(post("/assistant/drafts/" + draftId(page) + "/accept").param("mode", "MERGE"))
        .andExpect(status().isOk())
        .andExpect(header().string("HX-Redirect", "/plan?week=" + WEEK));
    assertThat(planning.week(anna, home, MONDAY).slots()).hasSize(1);
    assertThat(meals.recipeUse(anna, home)).hasSize(1);
  }

  @Test
  void aDraftWithoutRecipesSaysNothingAboutNewMeals() throws Exception {
    String page =
        body(
            asAnna(post("/assistant/drafts").param("week", WEEK).param("request", "x"))
                .andExpect(status().isOk()));

    assertThat(page)
        .doesNotContain("assistant-new-meals")
        .doesNotContain("Receptből")
        .doesNotContain("Recept megnyitása");
  }

  @Test
  void withNoFolderConnectedTheDraftIsMadeAsBefore() throws Exception {
    recipes.disconnect(anna, home);

    assertThat(recipeDraft()).contains("Tökkrémleves").doesNotContain("assistant-new-meals");
  }

  @Test
  void addingTheRecipeTurnsTheCardIntoAMeal() throws Exception {
    String page = recipeDraft();

    String after =
        body(
            asAnna(
                    post(
                        "/assistant/drafts/"
                            + draftId(page)
                            + "/items/"
                            + recipeItem(page)
                            + "/idea"))
                .andExpect(status().isOk()));

    assertThat(after).contains("Felvéve az ételek közé").doesNotContain("Receptből készülő");
    assertThat(mealCount()).isEqualTo(1);
  }

  @Test
  void aRecipeThatIsGoneIsNamedInTheDraftAndNothingIsWritten() throws Exception {
    String page = recipeDraft();
    String draft = "/assistant/drafts/" + draftId(page);
    recipes.disconnect(anna, home);

    for (String url :
        new String[] {draft + "/accept", draft + "/items/" + recipeItem(page) + "/idea"}) {
      String refused = body(asAnna(post(url)).andExpect(status().isUnprocessableContent()));

      assertThat(refused)
          .contains("receptje már nincs a receptmappában")
          .contains("id=\"assistant-draft\"");
    }
    assertThat(mealCount()).isZero();
  }

  @Test
  void thePickSheetOffersARecipeAndChoosingItPlansItsNewMeal() throws Exception {
    String sheet =
        body(
            asAnna(post("/assistant/slot").param("date", "2020-05-12").param("slotType", "DINNER"))
                .andExpect(status().isOk()));
    assertThat(sheet)
        .contains("hx-post=\"/assistant/slot/recipe\"")
        .contains("Új étel készül belőle");
    String file = group("name=\"fileId\" value=\"([^\"]+)\"", sheet);

    asAnna(
            post("/assistant/slot/recipe")
                .param("date", "2020-05-12")
                .param("slotType", "DINNER")
                .param("fileId", file))
        .andExpect(status().isOk())
        .andExpect(header().string("HX-Redirect", "/plan?week=" + WEEK + "#day-2020-05-12"))
        .andExpect(header().doesNotExist("HX-Refresh"));
    asAnna(
            post("/assistant/slot/recipe")
                .header("HX-Current-URL", "http://localhost/plan?week=" + WEEK)
                .param("date", "2020-05-13")
                .param("slotType", "LUNCH")
                .param("fileId", file))
        .andExpect(header().string("HX-Refresh", "true"));

    assertThat(planning.week(anna, home, MONDAY).slots()).hasSize(2);
    assertThat(mealCount()).isEqualTo(1);
  }

  @Test
  void aRecipeThatCannotBePlannedReplacesOnlyItsOwnRowWithTheReason() throws Exception {
    archiveTheMealOf("fakefile-lecso");

    String refused =
        body(
            asAnna(
                    post("/assistant/slot/recipe")
                        .param("date", "2020-05-12")
                        .param("slotType", "DINNER")
                        .param("fileId", "fakefile-lecso"))
                .andExpect(status().isUnprocessableContent()));

    assertThat(refused.strip())
        .startsWith("<li>")
        .contains("Régi fakefile-lecso")
        .contains("archivált");
    assertThat(planning.week(anna, home, MONDAY).slots()).isEmpty();
  }

  @Test
  void aFileIdThatIsMissingOrMadeUpIsRefusedLikeAFileThatIsGone() throws Exception {
    asAnna(post("/assistant/slot/recipe").param("date", "2020-05-12").param("slotType", "DINNER"))
        .andExpect(status().isUnprocessableContent());
    asAnna(post("/assistant/occasions/" + birthday() + "/recipes").param("fileId", "' or 1=1"))
        .andExpect(status().isUnprocessableContent());
    assertThat(mealCount()).isZero();
  }

  private long birthday() {
    return occasions
        .create(anna, home, new OccasionDetails("Party", MONDAY, OccasionType.BIRTHDAY, null))
        .id();
  }

  @Test
  void theOccasionsMenuOffersARecipeAndChoosingItPutsItsNewMealOnTheMenu() throws Exception {
    long party = birthday();
    String url = "/assistant/occasions/" + party;
    String offered = body(asAnna(post(url + "/menu")).andExpect(status().isOk()));
    assertThat(offered).contains("hx-post=\"" + url + "/recipes\"").contains(LINK);
    String file = group("name=\"fileId\" value=\"([^\"]+)\"", offered);

    asAnna(post(url + "/recipes").param("fileId", file))
        .andExpect(header().string("HX-Redirect", "/occasions/" + party))
        .andExpect(header().doesNotExist("HX-Refresh"));
    asAnna(
            post(url + "/recipes")
                .header("HX-Current-URL", "http://localhost/occasions/" + party)
                .param("fileId", file))
        .andExpect(header().string("HX-Refresh", "true"));
    assertThat(occasions.find(anna, home, party).menu()).hasSize(2);
    assertThat(mealCount()).isEqualTo(1);

    String gone =
        body(
            asAnna(post(url + "/recipes").param("fileId", "fakefile-lasagne"))
                .andExpect(status().isUnprocessableContent()));
    assertThat(gone).contains("Ez a recept már nincs a receptmappában");
  }

  @Test
  void aMenuRecipeWithoutAReasonHasNoEmptyLine() throws Exception {
    long party = birthday();
    model.setIdeaReason("");

    assertThat(body(asAnna(post("/assistant/occasions/" + party + "/menu"))))
        .contains("data-recipe")
        .doesNotContain("whitespace-pre-line");
  }

  @Test
  void aDriveThatDoesNotAnswerHasItsOwnSentence() {
    assertThat(ErrorNotice.recipe(new RecipeSuggestionException(Reason.UNAVAILABLE, null)))
        .isEqualTo(new ErrorNotice("danger", "assistant.recipe.unavailable", null, false));
  }
}
