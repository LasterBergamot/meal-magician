package hu.lasterbergamot.mealmagician.recipes;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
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

/** The recipe picker's rows and notices ({@code GET /recipes/options}), in Hungarian. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-drive"})
class RecipeOptionsPagesTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();

  @Autowired private MockMvc mvc;
  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private DriveGateway drive;

  private long user;
  private long household;

  private void signedInWithAFolder(String folder) {
    String name = "opt" + SEQUENCE.incrementAndGet();
    user = HouseholdTestSupport.insertUser(jdbc, name);
    household = households.create(user, name).id();
    if (folder != null) {
      recipes.connect(user, name + "@example.com", household, folder);
    }
  }

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  private String options(String q, String name) throws Exception {
    return mvc.perform(
            get("/recipes/options")
                .param("q", q)
                .param("name", name)
                .with(signedInAs(user))
                .header("HX-Request", "true"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void rowsCarryTheFileIdAndNameAndShowThePathAndTheTextHint() throws Exception {
    signedInWithAFolder(FakeDriveGateway.ALPHA);

    String names = options("nagyi", "");
    String byText = options("tejfol", "");

    assertThat(names)
        .contains("role=\"option\"")
        .contains("data-value=\"fakefile-nagyisutije\"")
        .contains("data-label=\"nagyi_sutije.jpg\"")
        .contains("Sütemények")
        .doesNotContain("a szövegben")
        .doesNotContain("role=\"presentation\"");
    assertThat(byText).contains("data-value=\"fakefile-rakottkrumpli\"").contains("a szövegben");
  }

  @Test
  void aBlankQuerySuggestsFilesLikeTheMealName() throws Exception {
    signedInWithAFolder(FakeDriveGateway.ALPHA);

    String suggestions = options("", "Húsleves tésztával");

    assertThat(suggestions).contains("data-value=\"fakefile-husleves\"");
  }

  @Test
  void nothingFoundIsSaidInAnoticeRow() throws Exception {
    signedInWithAFolder(FakeDriveGateway.ALPHA);

    String none = options("zzzzzz", "");

    assertThat(none)
        .doesNotContain("role=\"option\"")
        .contains("role=\"presentation\"")
        .contains("Egyetlen receptfájl sem egyezik");
  }

  @Test
  void noFolderIsSaidInAnoticeRow() throws Exception {
    signedInWithAFolder(null);

    assertThat(options("leves", "")).contains("Még nincs receptmappa csatlakoztatva");
  }

  @Test
  void aDriveThatDoesNotAnswerIsNotShownAsNoMatch() throws Exception {
    signedInWithAFolder(FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("x", null)).when(drive).children(any());

    String html = options("leves", "");

    assertThat(html)
        .contains("A Google Drive most nem érhető el")
        .doesNotContain("Egyetlen receptfájl");
  }

  @Test
  void aFailedTextSearchKeepsTheNameRowsAndSaysSo() throws Exception {
    signedInWithAFolder(FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("x", null)).when(drive).textMatches(any());

    String html = options("leves", "");

    assertThat(html)
        .contains("data-value=\"fakefile-husleves\"")
        .contains("csak a fájlneveket néztem át");
  }
}
