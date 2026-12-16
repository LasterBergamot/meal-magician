package hu.lasterbergamot.mealmagician.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recipe files on meals (#198), against the dev profile's H2 so the mappings meet the real V16
 * schema. Each test runs in a transaction that is rolled back.
 */
@SpringBootTest
@ActiveProfiles("dev")
@Transactional
@RecordApplicationEvents
class MealRecipesTest {

  @Autowired private MealService meals;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;

  private long anna;
  private long bela;
  private long annasHome;
  private long belasHome;
  private long stew;

  @BeforeEach
  void setUp() {
    anna = HouseholdTestSupport.insertUser(jdbc, "anna");
    bela = HouseholdTestSupport.insertUser(jdbc, "bela");
    annasHome = households.create(anna, "Annas").id();
    belasHome = households.create(bela, "Belas").id();
    stew = meals.quickAdd(anna, annasHome, "Stew").id();
    // Load everything afresh, as a later request would: a meal that was just inserted in this
    // transaction is "write locked" in the session, which hides how a version increment behaves.
    reload();
  }

  /**
   * Forgets what the session has loaded, as the end of a request does. Within one transaction a
   * meal's version is raised once by a recipe change (a second lock request on the same loaded meal
   * does nothing), so a test that looks at two changes in a row reloads between them.
   */
  private void reload() {
    entityManager.flush();
    entityManager.clear();
  }

  private static RecipeFile file(String suffix) {
    return new RecipeFile("file-id-" + suffix, "Name " + suffix + ".pdf", "application/pdf");
  }

  private static List<String> ids(MealView meal) {
    return meal.recipes().stream().map(RecipeFile::fileId).toList();
  }

  private long mealChangedEvents() {
    return events.stream(MealChanged.class).count();
  }

  @Test
  void twoAddedFilesAreReadBackInTheOrderTheyWereAdded() {
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));
    MealView after = meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));

    assertThat(ids(after)).containsExactly("file-id-bbbbbb", "file-id-aaaaaa");
    assertThat(ids(meals.find(anna, annasHome, stew)))
        .containsExactly("file-id-bbbbbb", "file-id-aaaaaa");
  }

  @Test
  void aMealWithoutFilesHasAnEmptyListAndNotNull() {
    assertThat(meals.find(anna, annasHome, stew).recipes()).isNotNull().isEmpty();
  }

  @Test
  void addingTheSameFileTwiceKeepsOneLinkAndRaisesTheVersionOnce() {
    long before = meals.find(anna, annasHome, stew).version();

    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    reload();
    long once = meals.find(anna, annasHome, stew).version();
    long eventsAfterFirst = mealChangedEvents();
    MealView again = meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));

    assertThat(again.recipes()).hasSize(1);
    assertThat(once).isEqualTo(before + 1);
    assertThat(again.version()).isEqualTo(once);
    assertThat(mealChangedEvents()).isEqualTo(eventsAfterFirst);
  }

  @Test
  void theEleventhFileIsRefusedAndNothingIsWritten() {
    IntStream.range(0, 10)
        .forEach(i -> meals.addRecipe(anna, annasHome, stew, file("f" + "abcdefghij".charAt(i))));
    long version = meals.find(anna, annasHome, stew).version();

    assertThatThrownBy(() -> meals.addRecipe(anna, annasHome, stew, file("kkkkkk")))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.RECIPE_LIMIT);

    MealView after = meals.find(anna, annasHome, stew);
    assertThat(after.recipes()).hasSize(10);
    assertThat(after.version()).isEqualTo(version);
    // A file that is already linked is not an eleventh file.
    assertThat(meals.addRecipe(anna, annasHome, stew, file("fa")).recipes()).hasSize(10);
  }

  @Test
  void aFileIdThatIsNotADriveIdIsRefused() {
    RecipeFile bad = new RecipeFile("../etc/passwd", "x", "application/pdf");

    assertThatThrownBy(() -> meals.addRecipe(anna, annasHome, stew, bad))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
  }

  @Test
  void longNamesAndTypesAreCutToTheColumnSizes() {
    RecipeFile wide = new RecipeFile("file-id-wide00", "n".repeat(400), "m".repeat(200));

    RecipeFile stored = meals.addRecipe(anna, annasHome, stew, wide).recipes().get(0);

    assertThat(stored.name()).hasSize(300);
    assertThat(stored.mimeType()).hasSize(150);
  }

  @Test
  void createCarriesTheFilesInOrderAndDropsRepeats() {
    MealView created =
        meals.create(
            anna,
            annasHome,
            new MealDetails(
                "Soup",
                null,
                null,
                null,
                null,
                null,
                List.of(file("bbbbbb"), file("aaaaaa"), file("bbbbbb"))));

    assertThat(ids(created)).containsExactly("file-id-bbbbbb", "file-id-aaaaaa");
    assertThat(ids(meals.find(anna, annasHome, created.id())))
        .containsExactly("file-id-bbbbbb", "file-id-aaaaaa");
  }

  @Test
  void createWithMoreThanTenFilesIsRefusedAndLeavesNoMeal() {
    List<RecipeFile> eleven =
        IntStream.range(0, 11).mapToObj(i -> file("f" + "abcdefghijk".charAt(i))).toList();

    assertThatThrownBy(() ->
            meals.create(
                anna, annasHome, new MealDetails("Soup", null, null, null, null, null, eleven)))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.RECIPE_LIMIT);
    assertThat(meals.search(anna, annasHome, new MealSearch("Soup", null, false))).isEmpty();
  }

  @Test
  void anEditWithNullRecipesLeavesTheFilesAndAnEmptyListRemovesThem() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));

    MealView kept = meals.edit(anna, annasHome, stew, new MealDetails("Stew", null, null, null));
    MealView cleared =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails("Stew", null, null, null, null, null, List.of()));

    assertThat(ids(kept)).containsExactly("file-id-aaaaaa", "file-id-bbbbbb");
    assertThat(cleared.recipes()).isEmpty();
    assertThat(meals.find(anna, annasHome, stew).recipes()).isEmpty();
  }

  @Test
  void anEditWithTheNarrowerConstructorsAlsoLeavesTheFiles() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));

    meals.edit(anna, annasHome, stew, new MealDetails("Stew", null, null, null, null));
    meals.edit(anna, annasHome, stew, new MealDetails("Stew", null, null, null, null, List.of()));

    assertThat(ids(meals.find(anna, annasHome, stew))).containsExactly("file-id-aaaaaa");
  }

  @Test
  void anEditByDifferenceKeepsKeptFilesAddsNewOnesAndFollowsTheNewOrder() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));
    reload();
    long before = meals.find(anna, annasHome, stew).version();

    MealView edited =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails(
                "Stew", null, null, null, null, null, List.of(file("cccccc"), file("bbbbbb"))));

    assertThat(ids(edited)).containsExactly("file-id-cccccc", "file-id-bbbbbb");
    assertThat(ids(meals.find(anna, annasHome, stew)))
        .containsExactly("file-id-cccccc", "file-id-bbbbbb");
    assertThat(edited.version()).isGreaterThan(before);
  }

  @Test
  void reorderingTheKeptFilesIsAChangeAndRaisesTheVersion() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));
    reload();
    long before = meals.find(anna, annasHome, stew).version();

    MealView edited =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails(
                "Stew", null, null, null, null, null, List.of(file("bbbbbb"), file("aaaaaa"))));

    assertThat(ids(edited)).containsExactly("file-id-bbbbbb", "file-id-aaaaaa");
    assertThat(edited.version()).isEqualTo(before + 1);
    reload();
    assertThat(ids(meals.find(anna, annasHome, stew)))
        .containsExactly("file-id-bbbbbb", "file-id-aaaaaa");
  }

  @Test
  void aNotesOrLinkChangeTogetherWithAFileChangeRaisesTheVersionByOneToo() {
    long before = meals.find(anna, annasHome, stew).version();

    MealView notesToo =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails("Stew", "salty", null, null, null, null, List.of(file("aaaaaa"))));
    reload();
    MealView linkToo =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails(
                "Stew", "salty", "https://x.test/r", null, null, null, List.of(file("bbbbbb"))));

    assertThat(notesToo.version()).isEqualTo(before + 1);
    assertThat(linkToo.version()).isEqualTo(before + 2);
  }

  @Test
  void aFileChangeAloneRaisesTheVersionByExactlyOne() {
    long before = meals.find(anna, annasHome, stew).version();

    MealView edited =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails("Stew", null, null, null, null, null, List.of(file("aaaaaa"))));

    assertThat(edited.version()).isEqualTo(before + 1);
  }

  @Test
  void aFileChangeTogetherWithAFieldChangeStillRaisesTheVersionByOne() {
    long before = meals.find(anna, annasHome, stew).version();

    MealView edited =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails("Stew 2", null, null, null, null, null, List.of(file("aaaaaa"))));

    assertThat(edited.version()).isEqualTo(before + 1);
  }

  @Test
  void anEditThatKeepsTheSameFilesInTheSameOrderLeavesTheVersionAlone() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    long before = meals.find(anna, annasHome, stew).version();

    MealView edited =
        meals.edit(
            anna,
            annasHome,
            stew,
            new MealDetails("Stew", null, null, null, null, null, List.of(file("aaaaaa"))));

    assertThat(edited.version()).isEqualTo(before);
  }

  @Test
  void aFormOpenedBeforeAFileWasAddedIsRefusedAsStale() {
    long opened = meals.find(anna, annasHome, stew).version();
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    reload();

    assertThatThrownBy(() ->
            meals.edit(anna, annasHome, stew, new MealDetails("Stew", null, null, null), opened))
        .isInstanceOf(OptimisticLockingFailureException.class);
  }

  @Test
  void aFormOpenedBeforeAFileWasRemovedIsRefusedAsStale() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    reload();
    long opened = meals.find(anna, annasHome, stew).version();
    meals.removeRecipe(anna, annasHome, stew, "file-id-aaaaaa");
    reload();

    assertThatThrownBy(() ->
            meals.edit(anna, annasHome, stew, new MealDetails("Stew", null, null, null), opened))
        .isInstanceOf(OptimisticLockingFailureException.class);
  }

  @Test
  void removingAFileKeepsTheOthersInOrderAndRaisesTheVersion() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));
    meals.addRecipe(anna, annasHome, stew, file("cccccc"));
    reload();
    long before = meals.find(anna, annasHome, stew).version();

    MealView after = meals.removeRecipe(anna, annasHome, stew, "file-id-bbbbbb");
    reload();
    MealView appended = meals.addRecipe(anna, annasHome, stew, file("dddddd"));

    assertThat(after.version()).isEqualTo(before + 1);
    assertThat(ids(after)).containsExactly("file-id-aaaaaa", "file-id-cccccc");
    assertThat(ids(appended)).containsExactly("file-id-aaaaaa", "file-id-cccccc", "file-id-dddddd");
  }

  @Test
  void removingAFileThatIsNotLinkedChangesNothing() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    long before = meals.find(anna, annasHome, stew).version();
    long eventsBefore = mealChangedEvents();

    MealView after = meals.removeRecipe(anna, annasHome, stew, "file-id-zzzzzz");

    assertThat(ids(after)).containsExactly("file-id-aaaaaa");
    assertThat(after.version()).isEqualTo(before);
    assertThat(mealChangedEvents()).isEqualTo(eventsBefore);
  }

  @Test
  void addingAndRemovingPublishMealChanged() {
    long eventsBefore = mealChangedEvents();

    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.removeRecipe(anna, annasHome, stew, "file-id-aaaaaa");

    assertThat(mealChangedEvents()).isEqualTo(eventsBefore + 2);
  }

  @Test
  void refreshingNamesChangesOnlyTheNameAndNeitherVersionNorEvent() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));
    long before = meals.find(anna, annasHome, stew).version();
    long eventsBefore = mealChangedEvents();

    int changed =
        meals.refreshRecipeNames(
            anna,
            annasHome,
            Map.of(
                "file-id-aaaaaa", "Renamed.pdf",
                "file-id-bbbbbb", "Name bbbbbb.pdf",
                "file-id-nobody", "Unused.pdf"));
    jdbc.execute("select 1");

    MealView after = meals.find(anna, annasHome, stew);
    assertThat(changed).isEqualTo(1);
    assertThat(after.recipes().get(0).name()).isEqualTo("Renamed.pdf");
    assertThat(after.recipes().get(1).name()).isEqualTo("Name bbbbbb.pdf");
    assertThat(after.version()).isEqualTo(before);
    assertThat(mealChangedEvents()).isEqualTo(eventsBefore);
  }

  @Test
  void refreshingWithNothingToDoOrABlankNameChangesNothing() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));

    assertThat(meals.refreshRecipeNames(anna, annasHome, Map.of())).isZero();
    assertThat(meals.refreshRecipeNames(anna, annasHome, Map.of("file-id-aaaaaa", "  "))).isZero();
    assertThat(meals.refreshRecipeNames(anna, annasHome, Map.of("file-id-aaaaaa", "x".repeat(400))))
        .isEqualTo(1);
    assertThat(meals.find(anna, annasHome, stew).recipes().get(0).name()).hasSize(300);
  }

  @Test
  void refreshingNamesNeverTouchesAnotherHouseholdsLinks() {
    long belasMeal = meals.quickAdd(bela, belasHome, "Bela's stew").id();
    meals.addRecipe(bela, belasHome, belasMeal, file("aaaaaa"));

    int changed =
        meals.refreshRecipeNames(anna, annasHome, Map.of("file-id-aaaaaa", "Anna renamed.pdf"));

    assertThat(changed).isZero();
    assertThat(meals.find(bela, belasHome, belasMeal).recipes().get(0).name())
        .isEqualTo("Name aaaaaa.pdf");
  }

  @Test
  void recipeUseListsEveryMealThatCarriesAFileWithItsArchivedFlag() {
    long soup = meals.quickAdd(anna, annasHome, "Soup").id();
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, soup, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, soup, file("bbbbbb"));
    meals.archive(anna, annasHome, soup);
    long belasMeal = meals.quickAdd(bela, belasHome, "Bela's").id();
    meals.addRecipe(bela, belasHome, belasMeal, file("aaaaaa"));

    assertThat(meals.recipeUse(anna, annasHome))
        .containsExactly(
            new RecipeUse("file-id-aaaaaa", soup, "Soup", true),
            new RecipeUse("file-id-bbbbbb", soup, "Soup", true),
            new RecipeUse("file-id-aaaaaa", stew, "Stew", false));
  }

  @Test
  void searchReturnsEachMealsOwnFiles() {
    long soup = meals.quickAdd(anna, annasHome, "Soup").id();
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    meals.addRecipe(anna, annasHome, stew, file("bbbbbb"));
    meals.addRecipe(anna, annasHome, soup, file("cccccc"));
    long plain = meals.quickAdd(anna, annasHome, "Plain").id();

    Map<Long, List<String>> found =
        meals.search(anna, annasHome, new MealSearch(null, null, false)).stream()
            .collect(java.util.stream.Collectors.toMap(MealView::id, MealRecipesTest::ids));

    assertThat(found.get(stew)).containsExactly("file-id-aaaaaa", "file-id-bbbbbb");
    assertThat(found.get(soup)).containsExactly("file-id-cccccc");
    assertThat(found.get(plain)).isEmpty();
  }

  @Test
  void anotherHouseholdsMealIsNotFoundByEveryNewMethod() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));
    RecipeFile bad = new RecipeFile("???", "x", "x");

    assertThatThrownBy(() -> meals.addRecipe(bela, belasHome, stew, file("bbbbbb")))
        .isInstanceOf(MealNotFoundException.class);
    // The meal is looked up before the file is checked, so a stranger learns nothing from the
    // answer even when the file is also invalid.
    assertThatThrownBy(() -> meals.addRecipe(bela, belasHome, stew, bad))
        .isInstanceOf(MealNotFoundException.class);
    assertThatThrownBy(() -> meals.removeRecipe(bela, belasHome, stew, "file-id-aaaaaa"))
        .isInstanceOf(MealNotFoundException.class);
    assertThatThrownBy(() ->
            meals.edit(
                bela,
                belasHome,
                stew,
                new MealDetails("X", null, null, null, null, null, List.of())))
        .isInstanceOf(MealNotFoundException.class);
    assertThat(ids(meals.find(anna, annasHome, stew))).containsExactly("file-id-aaaaaa");
  }

  @Test
  void aStrangerGetsHouseholdNotFoundFromEveryNewMethod() {
    assertThatThrownBy(() -> meals.addRecipe(bela, annasHome, stew, file("aaaaaa")))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> meals.removeRecipe(bela, annasHome, stew, "file-id-aaaaaa"))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> meals.refreshRecipeNames(bela, annasHome, Map.of("a", "b")))
        .isInstanceOf(HouseholdNotFoundException.class);
    assertThatThrownBy(() -> meals.recipeUse(bela, annasHome))
        .isInstanceOf(HouseholdNotFoundException.class);
  }

  @Test
  void theDatabaseRefusesALinkBetweenAMealAndAnotherHousehold() {
    assertThatThrownBy(() ->
            jdbc.update(
                "insert into meal_recipe (meal_id, household_id, file_id, name, mime_type,"
                    + " position) values (?, ?, 'file-id-aaaaaa', 'n', 'application/pdf', 0)",
                stew,
                belasHome))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void deletingAHouseholdRemovesItsLinks() {
    meals.addRecipe(anna, annasHome, stew, file("aaaaaa"));

    jdbc.update("delete from household where id = ?", annasHome);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from meal_recipe where household_id = ?",
                Integer.class,
                annasHome))
        .isZero();
  }
}
