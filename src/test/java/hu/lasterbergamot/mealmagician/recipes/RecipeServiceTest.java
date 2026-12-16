package hu.lasterbergamot.mealmagician.recipes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeFileLookup;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.household.OwnerOnlyException;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveContent;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveEntry;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * The recipes service end to end on the dev profile's H2 with the fake Drive: connecting, the
 * isolation between households, search and the behaviour when Drive fails. The tests are not
 * transactional (a unique-key clash must really happen), so every test makes its own people and the
 * connected folders are cleared afterwards.
 */
@SpringBootTest
@ActiveProfiles({"dev", "fake-drive"})
@ExtendWith(OutputCaptureExtension.class)
class RecipeServiceTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();

  /** The made-up owner of the fake's "not yours" folder. */
  private static final String SOMEONE_ELSE = "someone.else@fake.invalid";

  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private MealService meals;
  @Autowired private RecipeFileLookup lookup;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private DriveGateway drive;

  /** A person with a household of their own. */
  private record Home(long userId, String email, long householdId) {}

  private Home home() {
    String name = "rec" + SEQUENCE.incrementAndGet();
    long user = HouseholdTestSupport.insertUser(jdbc, name);
    long household = households.create(user, name + " home").id();
    return new Home(user, name + "@example.com", household);
  }

  private long memberOf(Home home) {
    String name = "mem" + SEQUENCE.incrementAndGet();
    long user = HouseholdTestSupport.insertUser(jdbc, name);
    jdbc.update(
        "insert into membership (household_id, user_id, role, joined_at) values (?, ?, 'MEMBER', now())",
        home.householdId(),
        user);
    return user;
  }

  private Home connected(String folder) {
    Home home = home();
    recipes.connect(home.userId(), home.email(), home.householdId(), folder);
    return home;
  }

  private static List<String> names(RecipeSearchResult result) {
    return result.hits().stream().map(hit -> hit.file().name()).toList();
  }

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  @Test
  void theModuleIsOnAndTheFolderPageKnowsTheAccount() {
    Home home = home();

    FolderStatus status = recipes.status(home.userId(), home.householdId());

    assertThat(recipes.enabled()).isTrue();
    assertThat(status.connected()).isFalse();
    assertThat(status.available()).isTrue();
    assertThat(status.account()).isEqualTo("fake-runtime@fake.invalid");
    assertThat(status.folderName()).isNull();
    assertThat(status.fileCount()).isZero();
  }

  @Test
  void anOwnerConnectsAFolderAndAMemberSearchesIt() {
    Home home = connected(FakeDriveGateway.ALPHA);
    long member = memberOf(home);

    RecipeSearchResult result = recipes.search(member, home.householdId(), "leves", null, 10);

    assertThat(result.connected()).isTrue();
    assertThat(names(result)).containsExactly("Gulyásleves", "Húsleves.pdf");
    FolderStatus status = recipes.status(member, home.householdId());
    assertThat(status.connected()).isTrue();
    assertThat(status.folderName()).isEqualTo("Alpha recipes");
    assertThat(status.fileCount()).isEqualTo(5);
    assertThat(status.checkedAt()).isNotNull();
    assertThat(status.truncated()).isFalse();
    assertThat(status.available()).isTrue();
  }

  @Test
  void accentFreeNameWordsAndTextOnlyWordsAreFound() {
    Home alpha = connected(FakeDriveGateway.ALPHA);
    Home bravo = connected(FakeDriveGateway.BRAVO);

    RecipeSearchResult byText =
        recipes.search(alpha.userId(), alpha.householdId(), "tejfol", null, 10);
    RecipeSearchResult byName =
        recipes.search(bravo.userId(), bravo.householdId(), "tejfol", null, 10);

    assertThat(names(byText)).containsExactly("Rakott krumpli.docx");
    assertThat(byText.hits().get(0).byText()).isTrue();
    assertThat(byText.textSearchFailed()).isFalse();
    assertThat(names(byName)).containsExactly("Tejfölös csirke.pdf");
    assertThat(byName.hits().get(0).byText()).isFalse();
  }

  @Test
  void aFileInASubfolderCarriesItsFolderPath() {
    Home home = connected(FakeDriveGateway.ALPHA);

    RecipeSearchResult result =
        recipes.search(home.userId(), home.householdId(), "nagyi", null, 10);

    assertThat(result.hits()).hasSize(1);
    assertThat(result.hits().get(0).folderPath()).isEqualTo("Sütemények");
    assertThat(result.hits().get(0).file().kind().name()).isEqualTo("IMAGE");
  }

  @Test
  void twoHouseholdsNeverSeeEachOthersFiles() {
    Home alpha = connected(FakeDriveGateway.ALPHA);
    Home bravo = connected(FakeDriveGateway.BRAVO);

    // List: each sees only its own folder.
    assertThat(recipes.list(alpha.userId(), alpha.householdId()))
        .extracting(hit -> hit.file().name())
        .doesNotContain("Lasagne.pdf", "Tejfölös csirke.pdf")
        .contains("Húsleves.pdf");
    assertThat(recipes.list(bravo.userId(), bravo.householdId()))
        .extracting(hit -> hit.file().name())
        .containsExactlyInAnyOrder("Lasagne.pdf", "Tejfölös csirke.pdf");
    // Search by name and by text. Google's text search returns the other folder's files too; they
    // must be dropped. "tejfol" matches Rakott krumpli's text in alpha and Tejfölös csirke's name
    // in bravo, in both households' Google answers.
    assertThat(names(recipes.search(bravo.userId(), bravo.householdId(), "krumpli", null, 10)))
        .isEmpty();
    assertThat(names(recipes.search(bravo.userId(), bravo.householdId(), "tejfol", null, 10)))
        .containsExactly("Tejfölös csirke.pdf");
    assertThat(names(recipes.search(alpha.userId(), alpha.householdId(), "csirke", null, 10)))
        .isEmpty();
    assertThat(names(recipes.search(alpha.userId(), alpha.householdId(), "paprika", null, 10)))
        .isEmpty();
    // The catalog's lookup.
    assertThat(
            lookup.find(
                bravo.userId(),
                bravo.householdId(),
                List.of("fakefile-husleves", "fakefile-lasagne")))
        .containsOnlyKeys("fakefile-lasagne");
    assertThat(
            recipes.check(
                alpha.userId(),
                alpha.householdId(),
                List.of("fakefile-husleves", "fakefile-lasagne")))
        .containsEntry("fakefile-husleves", FileState.OK)
        .containsEntry("fakefile-lasagne", FileState.MISSING);
  }

  @Test
  void anotherHouseholdsMemberGetsNotFoundEverywhere() {
    Home home = connected(FakeDriveGateway.ALPHA);
    Home stranger = home();

    assertThatThrownBy(() -> recipes.status(stranger.userId(), home.householdId()))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> recipes.search(stranger.userId(), home.householdId(), "leves", "", 5))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> recipes.list(stranger.userId(), home.householdId()))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> recipes.check(stranger.userId(), home.householdId(), List.of("x")))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> recipes.find(stranger.userId(), home.householdId(), List.of("x")))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> recipes.refresh(stranger.userId(), home.householdId()))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() ->
            recipes.connect(
                stranger.userId(), stranger.email(), home.householdId(), FakeDriveGateway.BRAVO))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> recipes.disconnect(stranger.userId(), home.householdId()))
        .isInstanceOf(HouseholdNotFoundException.class);
  }

  @Test
  void aPlainMemberCannotConnectOrDisconnect() {
    Home home = connected(FakeDriveGateway.ALPHA);
    long member = memberOf(home);

    assertThatThrownBy(() ->
            recipes.connect(
                member, "member@example.com", home.householdId(), FakeDriveGateway.BRAVO))
        .isInstanceOf(OwnerOnlyException.class);
    assertThatThrownBy(() -> recipes.disconnect(member, home.householdId()))
        .isInstanceOf(OwnerOnlyException.class);
    assertThat(recipes.status(member, home.householdId()).connected()).isTrue();
  }

  @ParameterizedTest
  @CsvSource({
    "https://example.com, LINK_INVALID",
    "'', LINK_INVALID",
    "fakefolder-notshared, NOT_SHARED",
    "https://drive.google.com/drive/folders/fakefolder-notshared?usp=sharing, NOT_SHARED",
    "fakefile-husleves, NOT_A_FOLDER",
    "fakefolder-notyours, NOT_YOURS",
    "fakefolder-down, UNAVAILABLE",
  })
  void aFolderThatCannotBeUsedIsRefusedWithTheReason(String link, FolderProblem problem) {
    Home home = home();

    assertThatThrownBy(() -> recipes.connect(home.userId(), home.email(), home.householdId(), link))
        .isInstanceOfSatisfying(
            FolderRefusedException.class,
            refused -> assertThat(refused.problem()).isEqualTo(problem));
    assertThat(recipes.status(home.userId(), home.householdId()).connected()).isFalse();
  }

  @Test
  void aFolderOwnedByTheConnectingPersonCanBeConnectedWhateverTheCaseOfTheAddress() {
    Home home = home();

    recipes.connect(
        home.userId(),
        "  " + SOMEONE_ELSE.toUpperCase() + " ",
        home.householdId(),
        "fakefolder-notyours");

    assertThat(recipes.status(home.userId(), home.householdId()).connected()).isTrue();
  }

  @Test
  void aFolderAlreadyConnectedElsewhereIsTaken() {
    connected(FakeDriveGateway.ALPHA);
    Home second = home();

    assertThatThrownBy(() ->
            recipes.connect(
                second.userId(), second.email(), second.householdId(), FakeDriveGateway.ALPHA))
        .isInstanceOfSatisfying(
            FolderRefusedException.class,
            refused -> assertThat(refused.problem()).isEqualTo(FolderProblem.TAKEN));
    assertThat(recipes.status(second.userId(), second.householdId()).connected()).isFalse();
  }

  @Test
  void connectingAnotherFolderReplacesTheFirstAndForgetsItsFiles() {
    Home home = connected(FakeDriveGateway.ALPHA);
    assertThat(names(recipes.search(home.userId(), home.householdId(), "leves", null, 10)))
        .isNotEmpty();

    recipes.connect(home.userId(), home.email(), home.householdId(), FakeDriveGateway.BRAVO);

    assertThat(names(recipes.search(home.userId(), home.householdId(), "leves", null, 10)))
        .isEmpty();
    assertThat(names(recipes.search(home.userId(), home.householdId(), "lasagne", null, 10)))
        .containsExactly("Lasagne.pdf");
    assertThat(recipes.status(home.userId(), home.householdId()).folderName())
        .isEqualTo("Bravo recipes");
  }

  @Test
  void reconnectingTheSameFolderIsFine() {
    Home home = connected(FakeDriveGateway.ALPHA);

    recipes.connect(home.userId(), home.email(), home.householdId(), FakeDriveGateway.ALPHA);

    assertThat(recipes.status(home.userId(), home.householdId()).connected()).isTrue();
  }

  @Test
  void disconnectingForgetsTheFolderAndAFreedFolderCanBeConnectedByAnotherHousehold() {
    Home home = connected(FakeDriveGateway.ALPHA);
    recipes.status(home.userId(), home.householdId());

    recipes.disconnect(home.userId(), home.householdId());

    RecipeSearchResult result =
        recipes.search(home.userId(), home.householdId(), "leves", null, 10);
    assertThat(result.connected()).isFalse();
    assertThat(result.hits()).isEmpty();
    assertThat(recipes.list(home.userId(), home.householdId())).isEmpty();
    assertThat(recipes.find(home.userId(), home.householdId(), List.of("fakefile-husleves")))
        .isEmpty();
    assertThat(recipes.check(home.userId(), home.householdId(), List.of("fakefile-husleves")))
        .containsEntry("fakefile-husleves", FileState.UNKNOWN);
    connected(FakeDriveGateway.ALPHA);
  }

  @Test
  void aBlankQuerySuggestsFilesLikeTheMealAndTheLimitAndLengthAreRespected() {
    Home home = connected(FakeDriveGateway.ALPHA);

    RecipeSearchResult suggested =
        recipes.search(home.userId(), home.householdId(), "  ", "Gulyás leves", 10);
    RecipeSearchResult limited =
        recipes.search(home.userId(), home.householdId(), "leves", null, 1);
    RecipeSearchResult none = recipes.search(home.userId(), home.householdId(), "leves", null, -3);
    RecipeSearchResult long100 =
        recipes.search(home.userId(), home.householdId(), "leves" + "x".repeat(200), null, 10);

    assertThat(names(suggested)).startsWith("Gulyásleves", "Húsleves.pdf");
    assertThat(suggested.hits()).noneMatch(RecipeHit::byText);
    assertThat(names(limited)).hasSize(1);
    assertThat(none.hits()).isEmpty();
    assertThat(long100.hits()).isEmpty();
    verify(drive, never()).textMatches("  ");
  }

  @Test
  void aMissingQueryMeansSuggestions() {
    Home home = connected(FakeDriveGateway.ALPHA);

    RecipeSearchResult result = recipes.search(home.userId(), home.householdId(), null, "Lecsó", 3);

    assertThat(names(result)).startsWith("Lecsó");
  }

  @Test
  void aTextOfFewerThanThreeCharactersIsNeverSentToGoogle() {
    Home home = connected(FakeDriveGateway.ALPHA);

    RecipeSearchResult result = recipes.search(home.userId(), home.householdId(), "le", null, 10);

    assertThat(names(result)).contains("Lecsó");
    verify(drive, never()).textMatches(any());
  }

  @Test
  void searchesUseTheKeptListAndARefreshLoadsItOnce() {
    Home home = connected(FakeDriveGateway.ALPHA);

    recipes.search(home.userId(), home.householdId(), "leves", null, 10);
    recipes.search(home.userId(), home.householdId(), "lecso", null, 10);
    recipes.list(home.userId(), home.householdId());
    // Two levels (the folder and its subfolder): two listings for one load.
    verify(drive, times(2)).children(any());

    FolderStatus refreshed = recipes.refresh(home.userId(), home.householdId());
    recipes.search(home.userId(), home.householdId(), "leves", null, 10);

    assertThat(refreshed.available()).isTrue();
    verify(drive, times(4)).children(any());
  }

  @Test
  void whenTextSearchFailsTheNameMatchesAreStillReturnedWithAFlag() {
    Home home = connected(FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("Drive did not answer", null))
        .when(drive)
        .textMatches(any());

    RecipeSearchResult result =
        recipes.search(home.userId(), home.householdId(), "leves", null, 10);

    assertThat(names(result)).containsExactly("Gulyásleves", "Húsleves.pdf");
    assertThat(result.textSearchFailed()).isTrue();
    assertThat(result.unavailable()).isFalse();
    assertThat(result.connected()).isTrue();
  }

  @Test
  void whenTheFirstListFailsNothingIsReportedAsMissing() {
    Home home = connected(FakeDriveGateway.ALPHA);
    doThrow(new RecipesUnavailableException("Drive did not answer", null))
        .when(drive)
        .children(any());

    RecipeSearchResult result =
        recipes.search(home.userId(), home.householdId(), "leves", null, 10);
    FolderStatus status = recipes.status(home.userId(), home.householdId());

    assertThat(result.unavailable()).isTrue();
    assertThat(result.connected()).isTrue();
    assertThat(result.hits()).isEmpty();
    assertThat(status.connected()).isTrue();
    assertThat(status.available()).isFalse();
    assertThat(status.folderName()).isEqualTo("Alpha recipes");
    assertThat(recipes.check(home.userId(), home.householdId(), List.of("fakefile-husleves")))
        .containsEntry("fakefile-husleves", FileState.UNKNOWN);
    assertThatThrownBy(() -> recipes.list(home.userId(), home.householdId()))
        .isInstanceOf(RecipesUnavailableException.class);
    assertThatThrownBy(() -> lookup.find(home.userId(), home.householdId(), List.of("x")))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void aFailedReloadKeepsServingTheOlderListAndChecksSayUnknown() {
    Home home = connected(FakeDriveGateway.ALPHA);
    recipes.status(home.userId(), home.householdId());
    doThrow(new RecipesUnavailableException("Drive did not answer", null))
        .when(drive)
        .children(any());

    FolderStatus refreshed = recipes.refresh(home.userId(), home.householdId());
    RecipeSearchResult result =
        recipes.search(home.userId(), home.householdId(), "leves", null, 10);

    assertThat(refreshed.available()).isFalse();
    assertThat(refreshed.fileCount()).isEqualTo(5);
    assertThat(names(result)).containsExactly("Gulyásleves", "Húsleves.pdf");
    assertThat(
            recipes.check(
                home.userId(), home.householdId(), List.of("fakefile-husleves", "nope-nope-nope")))
        .containsEntry("fakefile-husleves", FileState.UNKNOWN)
        .containsEntry("nope-nope-nope", FileState.UNKNOWN);
  }

  @Test
  void checkSeparatesPresentAndMissingFiles() {
    Home home = connected(FakeDriveGateway.ALPHA);

    Map<String, FileState> states =
        recipes.check(
            home.userId(), home.householdId(), List.of("fakefile-lecso", "fakefile-gone-gone"));

    assertThat(states)
        .containsEntry("fakefile-lecso", FileState.OK)
        .containsEntry("fakefile-gone-gone", FileState.MISSING);
  }

  @Test
  void aFolderThatShowsNoFilesYetIsNeverReportedMissingAndSkipsTheTextSearch() {
    Home home = home();
    recipes.connect(home.userId(), SOMEONE_ELSE, home.householdId(), FakeDriveGateway.NOT_YOURS);

    FolderStatus status = recipes.status(home.userId(), home.householdId());
    RecipeSearchResult result =
        recipes.search(home.userId(), home.householdId(), "leves", null, 10);

    assertThat(status.connected()).isTrue();
    assertThat(status.fileCount()).isZero();
    assertThat(status.available()).isTrue();
    assertThat(result.hits()).isEmpty();
    assertThat(result.textSearchFailed()).isFalse();
    assertThat(recipes.check(home.userId(), home.householdId(), List.of("fakefile-lecso")))
        .containsEntry("fakefile-lecso", FileState.UNKNOWN);
    verify(drive, never()).textMatches(any());
  }

  @Test
  void theCatalogLookupReturnsFilesAsTheMealLibraryStoresThem() {
    Home home = connected(FakeDriveGateway.ALPHA);

    Map<String, RecipeFile> found =
        lookup.find(
            home.userId(), home.householdId(), List.of("fakefile-lecso", "other-household-1"));

    assertThat(found).containsOnlyKeys("fakefile-lecso");
    assertThat(found.get("fakefile-lecso").name()).isEqualTo("Lecsó");
    assertThat(found.get("fakefile-lecso").mimeType())
        .isEqualTo("application/vnd.google-apps.document");
  }

  @Test
  void loadingTheListBringsTheNamesStoredOnMealsUpToDate() {
    Home home = connected(FakeDriveGateway.ALPHA);
    long meal = meals.quickAdd(home.userId(), home.householdId(), "Soup").id();
    meals.addRecipe(
        home.userId(),
        home.householdId(),
        meal,
        new RecipeFile("fakefile-husleves", "Old name.pdf", "application/pdf"));

    recipes.search(home.userId(), home.householdId(), "leves", null, 10);

    assertThat(
            jdbc.queryForObject(
                "select name from meal_recipe where meal_id = ?", String.class, meal))
        .isEqualTo("Húsleves.pdf");
  }

  @Test
  void nothingPersonalOrHouseholdSpecificIsLogged(CapturedOutput output) {
    Home home = home();
    recipes.connect(home.userId(), home.email(), home.householdId(), FakeDriveGateway.ALPHA);
    recipes.search(home.userId(), home.householdId(), "tejfol", null, 10);
    doThrow(new RecipesUnavailableException("Drive did not answer", null))
        .when(drive)
        .textMatches(any());
    recipes.search(home.userId(), home.householdId(), "krumpli", null, 10);

    assertThat(output.getAll())
        .doesNotContain("Húsleves")
        .doesNotContain("Rakott")
        .doesNotContain("tejfol")
        .doesNotContain("krumpli")
        .doesNotContain("fakefolder")
        .doesNotContain("fakefile")
        .doesNotContain(home.email());
  }

  private RecipeContent read(Home home, String fileId) {
    return recipes.read(home.userId(), home.householdId(), fileId);
  }

  @Test
  void aDocAndAWordFileAreReadAsTextAndAPdfAndAPhotoAsTheyAre() {
    Home home = connected(FakeDriveGateway.ALPHA);

    assertThat(read(home, "fakefile-lecso")).isEqualTo(new RecipeContent.Text("Lecsó"));
    assertThat(read(home, "fakefile-rakottkrumpli"))
        .isEqualTo(new RecipeContent.Text("Rakott krumpli\nkrumpli, tojás, kolbász, tejföl"));
    assertThat(read(home, "fakefile-husleves"))
        .isInstanceOfSatisfying(
            RecipeContent.Binary.class,
            pdf -> {
              assertThat(pdf.mimeType()).isEqualTo("application/pdf");
              assertThat(pdf).hasToString("Binary[application/pdf, 14 bytes]");
            });
    assertThat(read(home, "fakefile-nagyisutije")).isInstanceOf(RecipeContent.Binary.class);
    assertThat(new RecipeContent.Text("titok")).hasToString("Text[5 characters]");
  }

  @Test
  void aFileOfAnotherHouseholdOrAMadeUpIdIsMissingAndNothingIsDownloaded() {
    Home alpha = connected(FakeDriveGateway.ALPHA);
    connected(FakeDriveGateway.BRAVO);

    for (String id : List.of("fakefile-lasagne", "fakefile-nothere", "")) {
      assertThat(read(alpha, id))
          .isEqualTo(new RecipeContent.Unreadable(RecipeContent.Reason.MISSING));
    }
    assertThat(read(home(), "fakefile-lecso"))
        .isEqualTo(new RecipeContent.Unreadable(RecipeContent.Reason.MISSING));
    verify(drive, never()).content(any(), any(), anyInt());
  }

  @Test
  void onlyAMemberReadsAFile() {
    Home home = connected(FakeDriveGateway.ALPHA);
    Home stranger = home();

    assertThatThrownBy(() -> recipes.read(stranger.userId(), home.householdId(), "fakefile-lecso"))
        .isInstanceOf(HouseholdNotFoundException.class);
  }

  @ParameterizedTest
  @CsvSource({"MISSING, MISSING", "BLOCKED, BLOCKED", "TOO_LARGE, TOO_LARGE"})
  void whatDriveRefusesIsPassedOn(DriveContent.Status status, RecipeContent.Reason reason) {
    Home home = connected(FakeDriveGateway.ALPHA);
    doReturn(DriveContent.none(status)).when(drive).content(any(), any(), anyInt());

    assertThat(read(home, "fakefile-lecso")).isEqualTo(new RecipeContent.Unreadable(reason));
  }

  @Test
  void anEmptyOrDamagedFileAndAFailingDriveEachSaySo() {
    Home home = connected(FakeDriveGateway.ALPHA);
    doReturn(DriveContent.of(new byte[0])).when(drive).content(any(), any(), anyInt());

    for (String id : List.of("fakefile-lecso", "fakefile-rakottkrumpli", "fakefile-husleves")) {
      assertThat(read(home, id))
          .isEqualTo(new RecipeContent.Unreadable(RecipeContent.Reason.DAMAGED));
    }
    doThrow(new RecipesUnavailableException("down", null))
        .when(drive)
        .content(any(), any(), anyInt());
    assertThat(read(home, "fakefile-lecso"))
        .isEqualTo(new RecipeContent.Unreadable(RecipeContent.Reason.UNAVAILABLE));
  }

  @Test
  void aFileOfAnotherTypeIsNotDownloaded() {
    Home home = connected(FakeDriveGateway.ALPHA);
    doReturn(
            List.of(
                new DriveEntry(
                    "fakefile-video", "Film", "video/mp4", FakeDriveGateway.ALPHA, null, "", "")))
        .when(drive)
        .children(any());

    assertThat(read(home, "fakefile-video"))
        .isEqualTo(new RecipeContent.Unreadable(RecipeContent.Reason.UNSUPPORTED));
    verify(drive, never()).content(any(), any(), anyInt());
  }
}
