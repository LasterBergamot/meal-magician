package hu.lasterbergamot.mealmagician.assistant.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import hu.lasterbergamot.mealmagician.assistant.AcceptResult;
import hu.lasterbergamot.mealmagician.assistant.DraftClosedException;
import hu.lasterbergamot.mealmagician.assistant.DraftItemView;
import hu.lasterbergamot.mealmagician.assistant.DraftNotFoundException;
import hu.lasterbergamot.mealmagician.assistant.DraftStatus;
import hu.lasterbergamot.mealmagician.assistant.DraftView;
import hu.lasterbergamot.mealmagician.assistant.MenuSuggestions;
import hu.lasterbergamot.mealmagician.assistant.MenuSuggestions.MenuRecipe;
import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException;
import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException.Reason;
import hu.lasterbergamot.mealmagician.assistant.SlotSuggestion;
import hu.lasterbergamot.mealmagician.catalog.MealDetails;
import hu.lasterbergamot.mealmagician.catalog.MealSearch;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.MealView;
import hu.lasterbergamot.mealmagician.catalog.OccasionType;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.feedback.RatingService;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.household.MemberService;
import hu.lasterbergamot.mealmagician.planning.CopyMode;
import hu.lasterbergamot.mealmagician.planning.InvalidPlanException;
import hu.lasterbergamot.mealmagician.planning.MenuItemView;
import hu.lasterbergamot.mealmagician.planning.OccasionDetails;
import hu.lasterbergamot.mealmagician.planning.OccasionNotFoundException;
import hu.lasterbergamot.mealmagician.planning.OccasionService;
import hu.lasterbergamot.mealmagician.planning.PlanningService;
import hu.lasterbergamot.mealmagician.planning.SlotType;
import hu.lasterbergamot.mealmagician.planning.SlotView;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.recipes.RecipesDisabledException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recipe files without a meal in drafts, slot suggestions and occasion menus (#229): the real
 * recipes module with the fake Drive, the real catalog and planner, and a scripted model that calls
 * the search tool as Gemini would. Not transactional, so a refused write is really rolled back.
 */
@SpringBootTest
@ActiveProfiles({"dev", "fake-drive"})
class DraftRecipesTest {

  private static final AtomicInteger SEQUENCE = new AtomicInteger();
  private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
  private static final Locale EN = Locale.ENGLISH;
  private static final String LECSO = "fakefile-lecso";
  private static final String CAKE = "fakefile-nagyisutije";
  private static final RecipeFile LECSO_FILE =
      new RecipeFile(LECSO, "Lecsó", "application/vnd.google-apps.document");

  @Autowired private DraftStore store;
  @Autowired private DraftRepository drafts;
  @Autowired private DraftItemRepository items;
  @Autowired private MealService meals;
  @Autowired private PlanningService planning;
  @Autowired private RatingService ratings;
  @Autowired private OccasionService occasions;
  @Autowired private HouseholdService households;
  @Autowired private MemberService members;
  @Autowired private RecipeMeals recipeMeals;
  @Autowired private TransactionTemplate transaction;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private Clock clock;
  @MockitoSpyBean private RecipeService recipes;

  private final FakeChatModel model = new FakeChatModel();
  private ModelGateway gateway;
  private DraftService service;
  private MenuSuggester menus;

  private long anna;
  private long bela;
  private long home;
  private long other;
  private long stew;

  @BeforeEach
  void setUp() {
    var properties =
        new AiProperties(
            true,
            new BigDecimal("5.00"),
            BigDecimal.ONE,
            BigDecimal.ONE,
            768,
            Duration.ofSeconds(30),
            Duration.ofSeconds(120),
            "food-and-plan");
    UsageLedger ledger = mock(UsageLedger.class);
    when(ledger.record(anyLong(), anyLong(), anyLong())).thenReturn(1L);
    gateway =
        new ModelGateway(
            model,
            mock(EmbeddingModel.class),
            ledger,
            properties,
            ToolCallingManager.builder().build());
    var generator =
        new DraftGenerator(
            gateway,
            new PromptBuilder(),
            meals,
            members,
            planning,
            ratings,
            occasions,
            mock(EmbeddingIndex.class),
            recipes,
            clock,
            "test-model");
    service =
        new DraftService(
            store, drafts, items, generator, meals, planning, households, recipeMeals, transaction);
    menus =
        new MenuSuggester(
            gateway, new PromptBuilder(), meals, occasions, generator, recipeMeals, clock);

    String name = "dr" + SEQUENCE.incrementAndGet();
    anna = HouseholdTestSupport.insertUser(jdbc, name + "-anna");
    bela = HouseholdTestSupport.insertUser(jdbc, name + "-bela");
    home = households.create(anna, "Home").id();
    other = households.create(bela, "Other").id();
    recipes.connect(anna, name + "-anna@example.com", home, "fakefolder-alpha");
    recipes.connect(bela, name + "-bela@example.com", other, "fakefolder-bravo");
    stew = meals.quickAdd(anna, home, "Stew").id();
  }

  @AfterEach
  void cleanUp() {
    gateway.close();
    jdbc.update("delete from recipe_folder");
    for (long household : new long[] {home, other}) {
      jdbc.update("delete from assistant_draft where household_id = ?", household);
      jdbc.update("delete from meal_slot where household_id = ?", household);
      jdbc.update(
          "delete from occasion_item where occasion_id in"
              + " (select id from occasion where household_id = ?)",
          household);
      jdbc.update("delete from household where id = ?", household);
    }
    jdbc.update("delete from app_user where id in (?, ?)", anna, bela);
  }

  // ---- helpers ----

  private static String code(String fileId) {
    return RecipeCodes.fingerprint(fileId);
  }

  private static String recipe(int day, String slot, String fileId) {
    return ("{\"date\":\"%s\",\"slotType\":\"%s\",\"idea\":{\"name\":\"Made up\",\"reason\":\" Why not \","
            + "\"tags\":[\"guess\"],\"ingredients\":[\"guess\"],\"recipe\":\"%s\"}}")
        .formatted(MONDAY.plusDays(day), slot, code(fileId));
  }

  private static String library(int day, String slot, long mealId) {
    return "{\"date\":\"%s\",\"slotType\":\"%s\",\"mealId\":%d}"
        .formatted(MONDAY.plusDays(day), slot, mealId);
  }

  private static String idea(int day, String slot) {
    return "{\"date\":\"%s\",\"slotType\":\"%s\",\"idea\":{\"name\":\"Fish soup\",\"recipe\":\" \"}}"
        .formatted(MONDAY.plusDays(day), slot);
  }

  private static String json(String... itemJson) {
    return "{\"summary\":\"s\",\"items\":[%s]}".formatted(String.join(",", itemJson));
  }

  private static void searchAll(Prompt prompt) {
    FakeChatModel.tool(prompt, "searchRecipes", "{\"query\":\"\",\"limit\":1}");
  }

  /** Answers after a search for recipes without a meal, so the codes are known to the request. */
  private void afterSearch(String reply) {
    model.thenAnswer(prompt -> {
      searchAll(prompt);
      return reply;
    });
  }

  private DraftView draftOf(String... itemJson) {
    afterSearch(json(itemJson));
    return service.draftWeek(anna, home, EN, MONDAY, "x");
  }

  private MealView mealWithLecso(String name) {
    return meals.create(
        anna, home, new MealDetails(name, null, null, null, null, List.of(LECSO_FILE)));
  }

  private List<MealView> library() {
    return meals.search(anna, home, new MealSearch("", null, null, true));
  }

  private List<SlotView> week() {
    return planning.week(anna, home, MONDAY).slots();
  }

  private void assertRefused(Reason reason, String dish, Runnable action) {
    int before = library().size();
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            RecipeSuggestionException.class,
            e -> {
              assertThat(e.reason()).isEqualTo(reason);
              assertThat(e.dish()).isEqualTo(dish);
              assertThat(e).hasMessageContaining(reason.name());
              if (dish != null) {
                assertThat(e.getMessage()).doesNotContain(dish);
              }
            });
    assertThat(library()).hasSize(before);
  }

  // ---- drafting ----

  @Test
  void aRecipeWithoutAMealIsSuggestedUnderItsFileNameWithNothingGuessed() {
    DraftView draft = draftOf(library(0, "LUNCH", stew), recipe(1, "DINNER", CAKE));

    DraftItemView item = draft.items().get(1);
    assertThat(item.idea()).isTrue();
    assertThat(item.ideaName()).isEqualTo("nagyi sutije");
    assertThat(item.ideaReason()).isEqualTo("Why not");
    assertThat(item.ideaTags()).isEmpty();
    assertThat(item.ideaIngredients()).isEmpty();
    assertThat(item.recipeFileId()).isEqualTo(CAKE);
    assertThat(item.recipeHref()).isEqualTo("https://drive.google.com/open?id=" + CAKE);
    assertThat(draft.items().get(0).recipeHref()).isNull();
    assertThat(library()).extracting(MealView::name).containsExactly("Stew");
  }

  @Test
  void aFileThatHasAMealIsProposedAsThatMealAndAnArchivedOneIsDropped() {
    long[] made = new long[1];
    model.thenAnswer(prompt -> {
      searchAll(prompt);
      // Another member makes the meal while the model is thinking.
      made[0] = mealWithLecso("Our lecsó").id();
      return json(recipe(0, "LUNCH", LECSO));
    });

    DraftView draft = service.draftWeek(anna, home, EN, MONDAY, "x");

    assertThat(draft.items()).extracting(DraftItemView::mealId).containsExactly(made[0]);

    model.thenAnswer(prompt -> {
      FakeChatModel.tool(prompt, "searchRecipes", "{\"query\":\"lecso\",\"limit\":5}");
      return json(library(0, "LUNCH", stew), recipe(1, "LUNCH", LECSO));
    });
    meals.archive(anna, home, made[0]);

    assertThat(service.draftWeek(anna, home, EN, MONDAY, "x").items())
        .extracting(DraftItemView::mealId)
        .containsExactly(stew);
  }

  @Test
  void aCodeThatWasNotHandedOutInThisRequestIsDropped() {
    // The file is real and in the folder, but this request never searched for it.
    model.thenReply(json(library(0, "LUNCH", stew), recipe(1, "LUNCH", LECSO)));
    assertThat(service.draftWeek(anna, home, EN, MONDAY, "x").items()).hasSize(1);

    // A file of the other household's folder never gets a code here.
    assertThat(draftOf(library(0, "LUNCH", stew), recipe(1, "LUNCH", "fakefile-lasagne")).items())
        .hasSize(1);
  }

  @Test
  void aFollowUpKeepsTheRecipeFilesAndTheModelNeverSeesTheirIds() {
    DraftView draft = draftOf(library(0, "LUNCH", stew), recipe(1, "DINNER", LECSO));
    // No search this time: the draft itself gives the file its code.
    model.thenReply(json(recipe(2, "DINNER", LECSO)));

    DraftView refined = service.refine(anna, home, EN, draft.id(), "move it");

    assertThat(refined.items())
        .singleElement()
        .satisfies(item -> {
          assertThat(item.recipeFileId()).isEqualTo(LECSO);
          assertThat(item.ideaName()).isEqualTo("Lecsó");
          assertThat(item.date()).isEqualTo(MONDAY.plusDays(2));
        });
    assertThat(FakeChatModel.text(model.prompts.get(1)))
        .contains("\"recipe\":\"" + code(LECSO) + "\"")
        .doesNotContain(LECSO)
        .doesNotContain("drive.google.com");
  }

  // ---- adding one ----

  @Test
  void addingARecipeMakesAMealWithTheFileAndNoGuesses() {
    DraftView draft = draftOf(recipe(0, "LUNCH", CAKE));
    long item = draft.items().get(0).id();

    DraftView after = service.addIdeaToLibrary(anna, home, draft.id(), item);

    assertThat(after.items().get(0).idea()).isFalse();
    assertThat(after.items().get(0).recipeFileId()).isNull();
    MealView meal = meals.find(anna, home, after.items().get(0).mealId());
    assertThat(meal.name()).isEqualTo("nagyi sutije");
    assertThat(meal.recipes())
        .containsExactly(new RecipeFile(CAKE, "nagyi_sutije.jpg", "image/jpeg"));
    assertThat(meal.tags()).isEmpty();
    assertThat(meal.ingredients()).isEmpty();
    assertThat(meal.notes()).isNull();
  }

  @Test
  void addingARecipeThatGotAMealMeanwhileUsesThatMealWithoutAskingDrive() {
    DraftView draft = draftOf(recipe(0, "LUNCH", LECSO));
    long existing = mealWithLecso("Our lecsó").id();

    DraftView after = service.addIdeaToLibrary(anna, home, draft.id(), draft.items().get(0).id());

    assertThat(after.items().get(0).mealId()).isEqualTo(existing);
    assertThat(library()).hasSize(2);
    verify(recipes, never()).find(anyLong(), anyLong(), any());
  }

  @Test
  void addingARecipeIsRefusedWhenItsMealIsArchivedOrTheFileIsGoneOrDriveIsDown() {
    DraftView draft = draftOf(recipe(0, "LUNCH", LECSO));
    long item = draft.items().get(0).id();
    Runnable add = () -> service.addIdeaToLibrary(anna, home, draft.id(), item);

    doReturn(Map.of()).when(recipes).find(anyLong(), anyLong(), any());
    assertRefused(Reason.GONE, "Lecsó", add);

    doThrow(new RecipesUnavailableException("down", null))
        .when(recipes)
        .find(anyLong(), anyLong(), any());
    assertRefused(Reason.UNAVAILABLE, null, add);

    doThrow(new RecipesDisabledException()).when(recipes).find(anyLong(), anyLong(), any());
    assertRefused(Reason.UNAVAILABLE, null, add);

    meals.archive(anna, home, mealWithLecso("Old lecsó").id());
    assertRefused(Reason.ARCHIVED, "Old lecsó", add);
    assertThat(service.draft(anna, home, draft.id()).items().get(0).recipeFileId())
        .isEqualTo(LECSO);
  }

  // ---- accepting ----

  @Test
  void acceptMakesEachMealOncePlansItAndStillLeavesMadeUpIdeasOut() {
    DraftView draft =
        draftOf(
            library(0, "LUNCH", stew),
            recipe(1, "DINNER", LECSO),
            recipe(2, "DINNER", LECSO),
            recipe(3, "SNACK", CAKE),
            idea(4, "LUNCH"));
    // Drive is asked before the transaction, never inside it.
    doAnswer(
            call -> {
              assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
              return call.callRealMethod();
            })
        .when(recipes)
        .find(anyLong(), anyLong(), any());

    AcceptResult result = service.accept(anna, home, draft.id(), CopyMode.MERGE);

    assertThat(result).isEqualTo(new AcceptResult(4, 1));
    assertThat(library())
        .extracting(MealView::name)
        .containsExactlyInAnyOrder("Stew", "Lecsó", "nagyi sutije");
    long lecso =
        library().stream().filter(m -> m.name().equals("Lecsó")).findFirst().orElseThrow().id();
    assertThat(week()).extracting(SlotView::mealId).hasSize(4).contains(stew, lecso, lecso);
    assertThat(meals.recipeUse(anna, home)).hasSize(2);
  }

  @Test
  void aDraftOfOnlyRecipesCanBeAcceptedAndASecondAcceptMakesNothing() {
    DraftView draft = draftOf(recipe(0, "LUNCH", LECSO));

    assertThat(service.accept(anna, home, draft.id(), CopyMode.REPLACE))
        .isEqualTo(new AcceptResult(1, 0));
    assertThatThrownBy(() -> service.accept(anna, home, draft.id(), CopyMode.MERGE))
        .isInstanceOf(DraftClosedException.class);

    assertThat(library()).hasSize(2);
    assertThat(week()).hasSize(1);
  }

  @Test
  void anAcceptThatCannotUseARecipeWritesNothingAndLeavesTheDraftOpen() {
    DraftView draft =
        draftOf(library(0, "LUNCH", stew), recipe(1, "LUNCH", CAKE), recipe(2, "LUNCH", LECSO));
    Runnable accept = () -> service.accept(anna, home, draft.id(), CopyMode.REPLACE);

    doThrow(new RecipesUnavailableException("down", null))
        .when(recipes)
        .find(anyLong(), anyLong(), any());
    assertRefused(Reason.UNAVAILABLE, null, accept);

    // The cake can be made, the lecsó cannot: the cake's meal must not stay behind.
    doReturn(Map.of(CAKE, new RecipeFile(CAKE, "nagyi_sutije.jpg", "image/jpeg")))
        .when(recipes)
        .find(anyLong(), anyLong(), any());
    assertRefused(Reason.GONE, "Lecsó", accept);

    assertThat(week()).isEmpty();
    DraftView after = service.draft(anna, home, draft.id());
    assertThat(after.status()).isEqualTo(DraftStatus.OPEN);
    assertThat(after.items()).hasSize(3);
  }

  @Test
  void aPlanThatRefusesTheDraftTakesTheNewMealsBackToo() {
    DraftView draft = draftOf(library(0, "LUNCH", stew), recipe(1, "LUNCH", LECSO));
    meals.archive(anna, home, stew);

    assertThatThrownBy(() -> service.accept(anna, home, draft.id(), CopyMode.MERGE))
        .isInstanceOf(InvalidPlanException.class);

    assertThat(library()).extracting(MealView::name).containsExactly("Stew");
    assertThat(service.draft(anna, home, draft.id()).items()).hasSize(2);
  }

  @Test
  void anotherHouseholdCannotAddOrAccept() {
    DraftView draft = draftOf(recipe(0, "LUNCH", LECSO));
    long item = draft.items().get(0).id();

    assertThatThrownBy(() -> service.addIdeaToLibrary(bela, other, draft.id(), item))
        .isInstanceOf(DraftNotFoundException.class);
    assertThatThrownBy(() -> service.accept(bela, other, draft.id(), CopyMode.MERGE))
        .isInstanceOf(DraftNotFoundException.class);
    assertThat(meals.search(bela, other, new MealSearch("", null, null, true))).isEmpty();
  }

  // ---- one slot ----

  @Test
  void aSlotIsOfferedRecipesNextToMealsEachOnce() {
    afterSearch(
        ("{\"picks\":[{\"recipe\":\"%1$s\",\"reason\":\"a\"},{\"recipe\":\"%1$s\"},null,"
                + "{\"recipe\":\"nonsense\"},{},{\"mealId\":%2$d,\"reason\":\"b\"}]}")
            .formatted(code(CAKE).toUpperCase(Locale.ROOT), stew));

    assertThat(service.suggestSlot(anna, home, EN, MONDAY, SlotType.DINNER))
        .containsExactly(
            new SlotSuggestion(null, "nagyi sutije", "a", CAKE),
            new SlotSuggestion(stew, "Stew", "b", null));
    assertThat(library()).hasSize(1);
  }

  @Test
  void choosingARecipeForASlotMakesItsMealAndPlansItInOneStep() {
    service.planRecipe(anna, home, MONDAY, SlotType.DINNER, LECSO);

    assertThat(week())
        .extracting(slot -> meals.find(anna, home, slot.mealId()).name())
        .containsExactly("Lecsó");
    service.planRecipe(anna, home, MONDAY, SlotType.LUNCH, LECSO);
    assertThat(library()).hasSize(2);
    assertThat(week()).hasSize(2);
  }

  @Test
  void aFileOfAnotherHouseholdsFolderCannotBeChosen() {
    assertRefused(
        Reason.GONE,
        null,
        () -> service.planRecipe(anna, home, MONDAY, SlotType.DINNER, "fakefile-lasagne"));
    assertThat(week()).isEmpty();
  }

  // ---- an occasion's menu ----

  private long birthday() {
    return occasions
        .create(anna, home, new OccasionDetails("Party", MONDAY, OccasionType.BIRTHDAY, null))
        .id();
  }

  @Test
  void aMenuIsOfferedRecipesAndAFileWithAMealBecomesThatMeal() {
    long party = birthday();
    long[] made = new long[1];
    model.thenAnswer(prompt -> {
      searchAll(prompt);
      made[0] = mealWithLecso("Our lecsó").id();
      return ("{\"mealIds\":[%d],\"ideas\":[{\"name\":\"Soup\"},{\"name\":\"x\",\"reason\":\" fine \","
              + "\"recipe\":\"%s\"},{\"name\":\"y\",\"recipe\":\"%s\"},{\"name\":\"z\","
              + "\"recipe\":\"nonsense\"}]}")
          .formatted(stew, code(CAKE), code(LECSO));
    });

    MenuSuggestions found = menus.suggest(anna, home, EN, party);

    assertThat(found.meals())
        .extracting(MenuSuggestions.MenuMeal::mealId)
        .containsExactly(stew, made[0]);
    assertThat(found.ideas()).extracting(MenuSuggestions.MenuIdea::name).containsExactly("Soup");
    assertThat(found.recipes()).containsExactly(new MenuRecipe(CAKE, "nagyi sutije", "fine"));
    assertThat(found.recipes().get(0).href()).endsWith("?id=" + CAKE);
  }

  @Test
  void choosingARecipeForAMenuMakesItsMealAndAddsItOrDoesNeither() {
    long party = birthday();

    menus.addRecipe(anna, home, party, CAKE);

    assertThat(occasions.find(anna, home, party).menu())
        .extracting(MenuItemView::mealId)
        .containsExactly(meals.recipeUse(anna, home).get(0).mealId());
    assertRefused(Reason.GONE, null, () -> menus.addRecipe(anna, home, party, "fakefile-lasagne"));
    assertThatThrownBy(() -> menus.addRecipe(bela, other, party, "fakefile-lasagne"))
        .isInstanceOf(OccasionNotFoundException.class);
    assertThat(meals.search(bela, other, new MealSearch("", null, null, true))).isEmpty();
  }
}
