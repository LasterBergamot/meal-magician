package hu.lasterbergamot.mealmagician.assistant.internal;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.RecipeContent;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * "Fill in from the recipe" on the meal form (#231), with the fake Drive and the scripted model:
 * the button, the choice among several files, the proposal and every reason for not reading.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-ai", "fake-drive"})
@ExtendWith(OutputCaptureExtension.class)
class RecipeFillPagesTest {

  private static final String READ = "/assistant/recipes/read";

  @Autowired private MockMvc mvc;
  @Autowired private HouseholdService households;
  @Autowired private ScriptedChatModel model;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private RecipeService recipes;
  @MockitoSpyBean private DriveGateway drive;
  @MockitoSpyBean private UsageLedger ledger;

  private long anna;
  private long home;

  @BeforeEach
  void aHouseholdWithAFolder() {
    model.reset();
    anna = HouseholdTestSupport.insertUser(jdbc, "rf-anna");
    home = households.create(anna, "Annas").id();
    recipes.connect(anna, "rf-anna@example.com", home, "fakefolder-alpha");
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from recipe_folder where household_id = ?", home);
    jdbc.update("delete from assistant_usage where household_id = ?", home);
    jdbc.update("delete from household where id = ?", home);
    jdbc.update("delete from app_user where id = ?", anna);
  }

  private ResultActions asAnna(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.with(signedInAs(anna)).with(csrf()).header("HX-Request", "true"));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  @Test
  void theMealFormLoadsTheButtonWithTheNoteAboutGoogle() throws Exception {
    assertThat(body(asAnna(get("/meals/new")).andExpect(status().isOk())))
        .contains("hx-get=\"/assistant/recipes/entry\"");

    assertThat(body(asAnna(get("/assistant/recipes/entry")).andExpect(status().isOk())))
        .contains("Kitöltés a recept alapján", "Google Gemini dolgozza fel")
        .doesNotContain("recipe-fill-result", "role=\"alert\"");
  }

  @Test
  void theButtonIsNotThereWhileTheRecipesAreOff() throws Exception {
    doReturn(false).when(recipes).enabled();

    assertThat(body(asAnna(get("/assistant/recipes/entry")).andExpect(status().isNoContent())))
        .isEmpty();
  }

  @Test
  void oneLinkedRecipeIsReadAndItsNamesAreMarkedForTheirFields(CapturedOutput output)
      throws Exception {
    String page =
        body(
            asAnna(post(READ).param("recipes", "fakefile-rakottkrumpli"))
                .andExpect(status().isOk()));

    assertThat(page)
        .contains("Ezt találtam a receptben: Rakott krumpli.docx")
        .contains("data-for=\"meal-ingredients\" data-value=\"krumpli\"")
        .contains("data-for=\"meal-tags\" data-value=\"egytálétel\"");
    assertThat(model.requests().getLast()).contains("kolbász, tejföl");
    assertThat(output.getAll()).doesNotContain("fakefile-rakottkrumpli", "kolbász, tejföl");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assistant_usage where household_id = ?", Long.class, home))
        .isEqualTo(1);
  }

  @Test
  void withSeveralRecipesThePersonChoosesAndOnlyThatOneIsRead() throws Exception {
    String page =
        body(
            asAnna(post(READ).param("recipes", "fakefile-lecso", "fakefile-husleves"))
                .andExpect(status().isOk()));

    assertThat(page)
        .contains("Melyik receptet olvassam el?", "value=\"fakefile-lecso\"", "Húsleves.pdf")
        .doesNotContain("recipe-fill-result");
    verify(drive, never()).content(any(), any(), anyInt());

    assertThat(body(asAnna(post(READ).param("file", "fakefile-husleves"))))
        .contains("Ezt találtam a receptben: Húsleves.pdf");
  }

  @Test
  void hostileNamesAreEscapedAndAnAnswerWithOneListShowsOnlyThatList() throws Exception {
    model.setRecipeReply("{\"ingredients\":[\"<img src=x>\"],\"tags\":[]}");
    assertThat(body(asAnna(post(READ).param("recipes", "fakefile-lecso"))))
        .doesNotContain("<img", "meal-tags");

    model.setRecipeReply("{\"ingredients\":[],\"tags\":[\"leves\"]}");
    assertThat(body(asAnna(post(READ).param("recipes", "fakefile-lecso"))))
        .contains("meal-tags")
        .doesNotContain("meal-ingredients");
  }

  @Test
  void aFileWithoutARecipeSaysSo() throws Exception {
    model.setRecipeReply("{\"ingredients\":[],\"tags\":[]}");

    assertThat(body(asAnna(post(READ).param("recipes", "fakefile-lecso"))))
        .contains("Nem találtam receptet")
        .doesNotContain("recipe-fill-result");
  }

  @Test
  void anotherHouseholdsFileIsNotFoundAndNeverRead() throws Exception {
    for (String id : new String[] {"fakefile-lasagne", "' or 1=1"}) {
      assertThat(body(asAnna(post(READ).param("recipes", id)).andExpect(status().isNotFound())))
          .contains("Ez a fájl már nincs a receptmappában.");
    }
    assertThat(body(asAnna(post(READ)).andExpect(status().isOk())))
        .contains("Kitöltés a recept alapján")
        .doesNotContain("role=\"alert\"");
    verify(drive, never()).content(any(), any(), anyInt());
    assertThat(model.requests()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "UNSUPPORTED, Ezt a fájltípust",
    "TOO_LARGE, Legfeljebb 10 MB",
    "BLOCKED, letiltotta a letöltést",
    "DAMAGED, üres vagy sérült",
    "UNAVAILABLE, Drive most nem érhető el"
  })
  void everyReasonHasItsOwnMessageAndNoButtonThatWouldSaveTheMeal(
      RecipeContent.Reason reason, String message) throws Exception {
    doReturn(new RecipeContent.Unreadable(reason)).when(recipes).read(anyLong(), anyLong(), any());

    assertThat(
            body(
                asAnna(post(READ).param("recipes", "fakefile-lecso"))
                    .andExpect(status().isUnprocessableContent())))
        .contains(message, "Kitöltés a recept alapján")
        .doesNotContain("type=\"submit\"");
  }

  @Test
  void aUsedUpAllowanceAndAFailingModelAreSaidWithoutASubmitButton() throws Exception {
    model.setFailing(true);
    assertThat(
            body(
                asAnna(post(READ).param("recipes", "fakefile-lecso"))
                    .andExpect(status().isServiceUnavailable())))
        .contains("A varázsló most nem érhető el")
        .doesNotContain("type=\"submit\"");

    doThrow(new SpendCapExceededException(1, 1)).when(ledger).assertWithinCap(home);
    assertThat(
            body(
                asAnna(post(READ).param("recipes", "fakefile-lecso"))
                    .andExpect(status().isTooManyRequests())))
        .contains("Elfogyott a varázsló e havi kerete");
  }

  @Test
  void theChatOpensARecipeSomebodyAsksAboutAndSaysThatItsContentsGoToGoogle() throws Exception {
    assertThat(body(asAnna(get("/assistant")).andExpect(status().isOk())))
        .contains("ha egy receptről kérdezed, annak a tartalmát is");

    assertThat(
            body(
                asAnna(post("/assistant/chat").param("message", "Mi kell ehhez a recepthez?"))
                    .andExpect(status().isOk())))
        .contains("Opened: OK");
    verify(drive).content(any(), any(), anyInt());

    assertThat(body(asAnna(post("/assistant/chat").param("message", "Mi van szezonban?"))))
        .contains("Scripted answer");
    verify(drive).content(any(), any(), anyInt());
  }

  @Test
  void theChatWithoutAFolderHasNothingToOpen() throws Exception {
    recipes.disconnect(anna, home);

    assertThat(
            body(
                asAnna(post("/assistant/chat").param("message", "Mi kell ehhez a recepthez?"))
                    .andExpect(status().isOk())))
        .contains("Nothing to open");
  }
}
