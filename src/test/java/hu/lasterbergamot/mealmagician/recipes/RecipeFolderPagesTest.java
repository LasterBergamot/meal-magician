package hu.lasterbergamot.mealmagician.recipes;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The recipe folder card on the households page (#202), through the whole stack with the fake
 * Drive. Anna owns "Annas" with Bela as a plain member; Cili owns another household. The card's
 * states, the refusals, the Drive being down and the member's 204 and 403 are covered here.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-drive"})
class RecipeFolderPagesTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();
  private static final String LINK = "https://drive.google.com/drive/folders/";

  @Autowired private MockMvc mvc;
  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private DriveGateway drive;

  private long owner;
  private long member;
  private long household;
  private String name;

  @BeforeEach
  void anOwnerAndAMemberOfAHousehold() {
    name = "folder" + SEQUENCE.incrementAndGet();
    owner = HouseholdTestSupport.insertUser(jdbc, name + "-owner");
    member = HouseholdTestSupport.insertUser(jdbc, name + "-member");
    household = households.create(owner, name).id();
    jdbc.update(
        "insert into membership (household_id, user_id, role, joined_at) values (?, ?, 'MEMBER', now())",
        household,
        member);
  }

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  private ResultActions card(long userId) throws Exception {
    return mvc.perform(
        get("/recipes/folder").with(signedInAs(userId)).header("HX-Request", "true"));
  }

  private ResultActions submit(long userId, String path, String link) throws Exception {
    return mvc.perform(
        post(path)
            .with(signedInAs(userId))
            .with(csrf())
            .header("HX-Request", "true")
            .param("link", link));
  }

  private String html(ResultActions result) throws Exception {
    return result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  }

  @Test
  void theOwnerSeesTheStepsAndTheAddressWhenNothingIsConnected() throws Exception {
    String html = html(card(owner));

    assertThat(html)
        .contains("Oszd meg a mappát")
        .contains("Csatlakoztatás")
        .contains(recipes.status(owner, household).account())
        .doesNotContain("Leválasztás");
  }

  @Test
  void connectingAFolderShowsItsNameFileCountAndTheLastRead() throws Exception {
    String html = html(submit(owner, "/recipes/folder", LINK + FakeDriveGateway.ALPHA));

    long files = recipes.status(owner, household).fileCount();
    assertThat(html)
        .contains("Alpha recipes")
        .contains("Fájlok száma: " + files)
        .contains("Utoljára beolvasva")
        .contains("Leválasztás")
        .doesNotContain("recipe-folder-link");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "fakefolder-notshared | nem mutatja a mappát",
        "fakefile-husleves | nem mappára, hanem fájlra",
        "fakefolder-notyours | nem te vagy",
        "fakefolder-down | most nem érhető el",
        "https://example.com/not-drive | Ez nem egy Google Drive-mappa linkje"
      })
  void aRefusedLinkIsAnsweredWith422WithItsOwnMessageAndTheTypedLinkKept(
      String link, String message) throws Exception {
    submit(owner, "/recipes/folder", link)
        .andExpect(status().is(422))
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains(message)
                .contains("value=\"" + link + "\"")
                .doesNotContain("Alpha recipes"));
    assertThat(recipes.status(owner, household).connected()).isFalse();
  }

  @Test
  void aFolderAnotherHouseholdHasIsRefusedAsTaken() throws Exception {
    long otherOwner = HouseholdTestSupport.insertUser(jdbc, name + "-other");
    long other = households.create(otherOwner, name + "-other").id();
    recipes.connect(otherOwner, name + "-other@example.com", other, FakeDriveGateway.BRAVO);

    submit(owner, "/recipes/folder", LINK + FakeDriveGateway.BRAVO)
        .andExpect(status().is(422))
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("már csatlakoztatva van"));
  }

  @Test
  void aDriveThatIsDownShowsTheWarningAndNoLastRead() throws Exception {
    recipes.connect(owner, name + "@example.com", household, FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("down", null)).when(drive).children(any());

    String html = html(card(owner));

    assertThat(html)
        .contains("Alpha recipes")
        .contains("A Google Drive most nem érhető el")
        .contains("A fájllista régi lehet")
        .doesNotContain("Utoljára beolvasva");
  }

  @Test
  void refreshAnswersWithTheCardAgain() throws Exception {
    recipes.connect(owner, name + "@example.com", household, FakeDriveGateway.ALPHA);

    String html =
        html(
            mvc.perform(
                post("/recipes/folder/refresh")
                    .with(signedInAs(owner))
                    .with(csrf())
                    .header("HX-Request", "true")));

    assertThat(html).contains("Alpha recipes").contains("Leválasztás");
  }

  @Test
  void disconnectRemovesTheFolderAndAnswersWithTheConnectForm() throws Exception {
    recipes.connect(owner, name + "@example.com", household, FakeDriveGateway.ALPHA);

    String html =
        html(
            mvc.perform(
                post("/recipes/folder/disconnect")
                    .with(signedInAs(owner))
                    .with(csrf())
                    .header("HX-Request", "true")));

    assertThat(html).contains("Oszd meg a mappát").doesNotContain("Alpha recipes");
    assertThat(recipes.status(owner, household).connected()).isFalse();
  }

  @Test
  void aPlainMemberGetsNoCardAndCannotAct() throws Exception {
    recipes.connect(owner, name + "@example.com", household, FakeDriveGateway.ALPHA);

    card(member)
        .andExpect(status().isNoContent())
        .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEmpty());
    submit(member, "/recipes/folder", LINK + FakeDriveGateway.BRAVO)
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/recipes/folder/refresh")
                .with(signedInAs(member))
                .with(csrf())
                .header("HX-Request", "true"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/recipes/folder/disconnect")
                .with(signedInAs(member))
                .with(csrf())
                .header("HX-Request", "true"))
        .andExpect(status().isForbidden());
    assertThat(recipes.status(owner, household).connected()).isTrue();
  }

  @Test
  void theOwnersHouseholdPageLoadsTheCardOnlyForTheOwner() throws Exception {
    String ownersPage =
        mvc.perform(get("/households").with(signedInAs(owner)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String membersPage =
        mvc.perform(get("/households").with(signedInAs(member)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(ownersPage).contains("hx-get=\"/recipes/folder\"");
    assertThat(membersPage).doesNotContain("hx-get=\"/recipes/folder\"");
  }
}
