package hu.lasterbergamot.mealmagician.catalog;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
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
import org.springframework.transaction.annotation.Transactional;

/**
 * The meal form and the meal page with the recipes feature off (the default, no {@code fake-drive}
 * profile): no recipe field, no add button, no check, the two routes are a 404, and saving a meal
 * leaves the files it already links alone.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
class MealRecipesOffTest {

  private static final RecipeFile STEW =
      new RecipeFile("fakefile-husleves", "Húsleves.pdf", "application/pdf");

  @Autowired private MockMvc mvc;
  @Autowired private MealService meals;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;

  private long anna;
  private long home;
  private MealView withFile;

  @BeforeEach
  void aMealThatStillLinksAFile() {
    anna = HouseholdTestSupport.insertUser(jdbc, "recipes-off-anna");
    home = households.create(anna, "Recipes off").id();
    withFile = meals.addRecipe(anna, home, meals.quickAdd(anna, home, "Leves").id(), STEW);
  }

  private ResultActions asAnna(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.with(signedInAs(anna)).with(csrf()).header("HX-Request", "true"));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  @Test
  void theFormHasNoRecipeField() throws Exception {
    String html = body(asAnna(get("/meals/" + withFile.id() + "/edit")).andExpect(status().isOk()));

    assertThat(html).doesNotContain("meal-recipes").contains("meal-ingredients");
  }

  @Test
  void theMealPageStillListsTheFileButHasNoAddButtonRemoveButtonOrCheck() throws Exception {
    String html = body(asAnna(get("/meals/" + withFile.id())).andExpect(status().isOk()));

    assertThat(html)
        .contains("id=\"recipes\"")
        .contains("Húsleves.pdf")
        .doesNotContain("recipe-sheet")
        .doesNotContain("/recipes/check")
        .doesNotContain("/remove\"");
  }

  @Test
  void aMealWithoutFilesHasNoRecipeCard() throws Exception {
    long bare = meals.quickAdd(anna, home, "Üres").id();

    assertThat(body(asAnna(get("/meals/" + bare)).andExpect(status().isOk())))
        .doesNotContain("id=\"recipes\"");
  }

  @Test
  void bothRoutesAreA404() throws Exception {
    asAnna(post("/meals/" + withFile.id() + "/recipes").param("file", "fakefile-lecso"))
        .andExpect(status().isNotFound());
    asAnna(post("/meals/" + withFile.id() + "/recipes/fakefile-husleves/remove"))
        .andExpect(status().isNotFound());
  }

  @Test
  void savingTheMealLeavesItsFilesAloneWhateverWasPosted() throws Exception {
    asAnna(
            post("/meals/" + withFile.id())
                .param("version", String.valueOf(withFile.version()))
                .param("name", "Új név")
                .param("recipes", "fakefile-lecso"))
        .andExpect(status().isOk());

    MealView saved = meals.find(anna, home, withFile.id());
    assertThat(saved.name()).isEqualTo("Új név");
    assertThat(saved.recipes()).extracting(RecipeFile::fileId).containsExactly("fakefile-husleves");
  }

  @Test
  void aNewMealFromAFileOpensTheEmptyForm() throws Exception {
    String html =
        body(
            asAnna(get("/meals/new").param("recipe", "fakefile-lecso")).andExpect(status().isOk()));

    assertThat(html).doesNotContain("fakefile-lecso").doesNotContain("meal-recipes");
  }

  @Test
  void aNewMealIsCreatedWithoutFiles() throws Exception {
    asAnna(post("/meals").param("name", "Friss").param("recipes", "fakefile-lecso"))
        .andExpect(status().isOk());

    assertThat(
            meals.search(anna, home, new MealSearch("Friss", null, null, false)).get(0).recipes())
        .isEmpty();
  }
}
