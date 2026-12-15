package hu.lasterbergamot.mealmagician.recipes;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.catalog.RecipeFileLookup;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.shared.web.RecipesSwitchSource;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * The module with its switch off ({@code mm.recipes.enabled=false}, the default): the app starts
 * with no Drive client and no lookup, the quiet fragments answer 204 with no body, every other
 * route is a 404 and the service refuses to work.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
class RecipesOffTest {

  @Autowired private MockMvc mvc;
  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;

  private long user;
  private long household;

  @BeforeEach
  void aMemberWithAHousehold() {
    user = HouseholdTestSupport.insertUser(jdbc, "recipes-off");
    household = households.create(user, "Offs").id();
  }

  private MockHttpServletRequestBuilder signed(MockHttpServletRequestBuilder request) {
    return request.with(signedInAs(user)).with(csrf()).header("HX-Request", "true");
  }

  @Test
  void startsWithNoDriveClientAndNoCatalogLookup() {
    assertThat(recipes.enabled()).isFalse();
    assertThat(context.getBeanNamesForType(DriveGateway.class)).isEmpty();
    assertThat(context.getBeanNamesForType(RecipeFileLookup.class)).isEmpty();
    assertThat(context.getBean(RecipesSwitchSource.class).enabled()).isFalse();
  }

  @Test
  void theQuietFragmentsAnswerNoContentWithNoBody() throws Exception {
    for (String path : List.of("/recipes/options", "/recipes/folder", "/recipes/check")) {
      var response =
          mvc.perform(signed(get(path).param("q", "leves")))
              .andExpect(status().isNoContent())
              .andReturn()
              .getResponse();
      assertThat(response.getContentAsString()).as(path).isEmpty();
    }
  }

  @Test
  void theHouseholdPageHasNoFolderCardWhileOff() throws Exception {
    String page =
        mvc.perform(get("/households").with(signedInAs(user)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(page).doesNotContain("/recipes/folder");
  }

  @Test
  void everyOtherRouteIsNotFound() throws Exception {
    mvc.perform(signed(get("/recipes"))).andExpect(status().isNotFound());
    mvc.perform(signed(get("/recipes/files"))).andExpect(status().isNotFound());
    mvc.perform(signed(post("/recipes/folder").param("link", "x")))
        .andExpect(status().isNotFound());
  }

  @Test
  void theMealsPageHasNoMealsRecipesSwitch() throws Exception {
    String html =
        mvc.perform(get("/meals").with(signedInAs(user)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).contains("Ételek").doesNotContain("href=\"/recipes\"");
  }

  @Test
  void aVisitorWhoIsNotSignedInIsSentToSignIn() throws Exception {
    mvc.perform(get("/recipes/options")).andExpect(status().is3xxRedirection());
  }

  @Test
  void theServiceRefusesEverythingExceptTheSwitch() {
    assertThatThrownBy(() -> recipes.status(user, household))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.connect(user, "a@example.com", household, "x"))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.disconnect(user, household))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.refresh(user, household))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.search(user, household, "x", null, 5))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.list(user, household))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.check(user, household, List.of()))
        .isInstanceOf(RecipesDisabledException.class);
    assertThatThrownBy(() -> recipes.find(user, household, List.of()))
        .isInstanceOf(RecipesDisabledException.class);
  }
}
