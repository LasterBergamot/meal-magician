package hu.lasterbergamot.mealmagician.catalog.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import hu.lasterbergamot.mealmagician.catalog.IngredientSuggestion;
import hu.lasterbergamot.mealmagician.catalog.InvalidMealException;
import hu.lasterbergamot.mealmagician.catalog.MealProblem;
import hu.lasterbergamot.mealmagician.catalog.MealSearch;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.MealView;
import hu.lasterbergamot.mealmagician.catalog.OccasionType;
import hu.lasterbergamot.mealmagician.catalog.RecentMealsProvider;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** The small page models and the list factory of the meal pages, without a web layer. */
class MealPageModelsTest {

  private static MealView meal(long id, String name) {
    return new MealView(id, name, null, null, List.of(), List.of(), false, 0, List.of(), List.of());
  }

  // ---- MealFilter ----

  @Test
  void aFilterTrimsItsTextAndKnowsOnlyTwoSorts() {
    MealFilter filter = MealFilter.of("  soup ", " vegan", false, "nonsense");

    assertThat(filter.q()).isEqualTo("soup");
    assertThat(filter.tag()).isEqualTo("vegan");
    assertThat(filter.sort()).isEqualTo(MealFilter.RECENT);
    assertThat(MealFilter.of(null, null, false, "name").sort()).isEqualTo(MealFilter.NAME);
    assertThat(MealFilter.of(null, null, false, null).q()).isEmpty();
  }

  @Test
  void aFilterIsActiveWhenAnythingNarrowsTheList() {
    assertThat(MealFilter.of(null, null, false, null).active()).isFalse();
    assertThat(MealFilter.of("a", null, false, null).active()).isTrue();
    assertThat(MealFilter.of(null, "a", false, null).active()).isTrue();
    assertThat(MealFilter.of(null, null, true, null).active()).isTrue();
  }

  @Test
  void linksKeepTheSearchTextAndLeaveDefaultsOut() {
    MealFilter filter = MealFilter.of("crème & sugar", "", false, null);

    assertThat(filter.href()).isEqualTo("/meals?q=cr%C3%A8me%20%26%20sugar");
    assertThat(MealFilter.of(null, null, false, null).href()).isEqualTo("/meals");
    assertThat(filter.hrefSort(MealFilter.NAME))
        .isEqualTo("/meals?q=cr%C3%A8me%20%26%20sugar&sort=name");
    assertThat(filter.hrefToggleArchived()).endsWith("&archived=true");
    assertThat(filter.hrefClear()).isEqualTo("/meals");
  }

  @Test
  void pressingTheActiveTagAgainClearsItAndAnotherTagReplacesIt() {
    MealFilter filter = MealFilter.of(null, "Vegan", false, null);

    assertThat(filter.hrefToggleTag("vegan")).isEqualTo("/meals");
    assertThat(filter.hrefToggleTag("Quick")).isEqualTo("/meals?tag=Quick");
  }

  @Test
  void theNoRecipeSwitchIsKeptByEveryOtherLinkAndFlipsAlone() {
    MealFilter filter = MealFilter.of("soup", null, null, false, null, true);

    assertThat(filter.href()).isEqualTo("/meals?q=soup&recipe=none");
    assertThat(filter.hrefToggleArchived()).isEqualTo("/meals?q=soup&archived=true&recipe=none");
    assertThat(filter.hrefSort(MealFilter.NAME)).isEqualTo("/meals?q=soup&sort=name&recipe=none");
    assertThat(filter.hrefToggleNoRecipe()).isEqualTo("/meals?q=soup");
    assertThat(MealFilter.of(null, null, false, null).hrefToggleNoRecipe())
        .isEqualTo("/meals?recipe=none");
    assertThat(filter.hrefClear()).isEqualTo("/meals");
  }

  @Test
  void theNoRecipeSwitchNarrowsTheListLikeASearch() {
    MealFilter switched = MealFilter.of(null, null, null, false, null, true);

    assertThat(switched.narrows()).isTrue();
    assertThat(switched.active()).isTrue();
    assertThat(MealFilter.of(null, null, null, false, null, false).narrows()).isFalse();
    assertThat(MealFilter.of(null, null, false, null).noRecipe()).isFalse();
  }

  @Test
  void theNoRecipeFilterDropsMealsWithAFileAndKeepsTheFullChipLists() {
    MealService meals = mock(MealService.class);
    MealView withFile =
        new MealView(
            1,
            "a",
            null,
            null,
            List.of(),
            List.of(),
            false,
            0,
            List.of("Tojás"),
            List.of(new RecipeFile("file-id-soup0001", "A.pdf", "application/pdf")));
    when(meals.search(1, 2, new MealSearch("", "", "", false)))
        .thenReturn(List.of(withFile, meal(2, "b")));
    when(meals.search(1, 2, new MealSearch(null, null, null, false)))
        .thenReturn(List.of(withFile, meal(2, "b")));
    when(meals.tagNames(1, 2)).thenReturn(List.of("vegan"));

    MealsPage page =
        new MealsPageFactory(meals, provider(null))
            .page(1, 2, MealFilter.of(null, null, null, false, "name", true), "");

    assertThat(page.meals()).extracting(MealView::id).containsExactly(2L);
    assertThat(page.tags()).containsExactly("vegan");
    assertThat(page.ingredients()).containsExactly("Tojás");
  }

  // ---- MealsPage ----

  @Test
  void onlyAnUnfilteredEmptyListIsAnEmptyLibrary() {
    MealFilter none = MealFilter.of(null, null, false, null);
    MealFilter searched = MealFilter.of("x", null, false, null);

    assertThat(new MealsPage(none, List.of(), List.of(), List.of(), "").libraryEmpty()).isTrue();
    assertThat(new MealsPage(searched, List.of(), List.of(), List.of(), "").libraryEmpty())
        .isFalse();
    assertThat(new MealsPage(none, List.of(meal(1, "a")), List.of(), List.of(), "").libraryEmpty())
        .isFalse();
  }

  // ---- MealsPageFactory ----

  @SuppressWarnings("unchecked")
  private static ObjectProvider<RecentMealsProvider> provider(RecentMealsProvider value) {
    ObjectProvider<RecentMealsProvider> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(value);
    return provider;
  }

  @Test
  void withoutAPlannerTheRecentSortListsTheNewestFirst() {
    MealService meals = mock(MealService.class);
    when(meals.search(1, 2, new MealSearch("", "", "", false)))
        .thenReturn(List.of(meal(1, "a"), meal(3, "c"), meal(2, "b")));
    when(meals.tagNames(1, 2)).thenReturn(List.of("vegan"));

    MealsPage page =
        new MealsPageFactory(meals, provider(null))
            .page(1, 2, MealFilter.of(null, null, false, null), "");

    assertThat(page.meals()).extracting(MealView::id).containsExactly(3L, 2L, 1L);
    assertThat(page.tags()).containsExactly("vegan");
  }

  @Test
  void recentlyPlannedMealsComeFirstInPlannedOrderAndAMealPlannedTwiceCountsOnce() {
    MealService meals = mock(MealService.class);
    when(meals.search(1, 2, new MealSearch("", "", "", false)))
        .thenReturn(List.of(meal(1, "a"), meal(2, "b"), meal(3, "c")));
    RecentMealsProvider recent = mock(RecentMealsProvider.class);
    when(recent.recentMealIds(1, 2, MealsPageFactory.RECENT_LIMIT)).thenReturn(List.of(1L, 2L, 1L));

    MealsPage page =
        new MealsPageFactory(meals, provider(recent))
            .page(1, 2, MealFilter.of(null, null, false, null), "");

    assertThat(page.meals()).extracting(MealView::id).containsExactly(1L, 2L, 3L);
  }

  @Test
  void theNameSortKeepsTheServicesOrderAndNeverAsksThePlanner() {
    MealService meals = mock(MealService.class);
    when(meals.search(1, 2, new MealSearch("", "", "", false)))
        .thenReturn(List.of(meal(1, "a"), meal(3, "c")));
    RecentMealsProvider recent = mock(RecentMealsProvider.class);

    MealsPage page =
        new MealsPageFactory(meals, provider(recent))
            .page(1, 2, MealFilter.of(null, null, false, "name"), "");

    assertThat(page.meals()).extracting(MealView::id).containsExactly(1L, 3L);
    verifyNoInteractions(recent);
  }

  @Test
  void theIngredientChipsAreReadOffTheLibraryAndNarrowedListsStillShowThemAll() {
    MealService meals = mock(MealService.class);
    MealView soup = withIngredients(1, "Sör", "Őszibarack");
    MealView cake = withIngredients(2, "Tojás", "Őszibarack");
    when(meals.search(1, 2, new MealSearch("", "", "Tojás", false))).thenReturn(List.of(cake));
    when(meals.search(1, 2, new MealSearch(null, null, null, false)))
        .thenReturn(List.of(soup, cake));

    MealsPage narrowed =
        new MealsPageFactory(meals, provider(null))
            .page(1, 2, MealFilter.of(null, null, "Tojás", false, null), "");

    assertThat(narrowed.meals()).extracting(MealView::id).containsExactly(2L);
    assertThat(narrowed.ingredients()).containsExactly("Őszibarack", "Sör", "Tojás");
  }

  @Test
  void anUnfilteredListTakesTheIngredientChipsFromTheListedMealsWithoutAnotherSearch() {
    MealService meals = mock(MealService.class);
    when(meals.search(1, 2, new MealSearch("", "", "", false)))
        .thenReturn(List.of(withIngredients(1, "Tej"), meal(2, "plain")));

    MealsPage page =
        new MealsPageFactory(meals, provider(null))
            .page(1, 2, MealFilter.of(null, null, false, null), "");

    assertThat(page.ingredients()).containsExactly("Tej");
    verify(meals, times(1)).search(anyLong(), anyLong(), any());
  }

  private static MealView withIngredients(long id, String... ingredients) {
    return new MealView(
        id, "m" + id, null, null, List.of(), List.of(), false, 0, List.of(ingredients), List.of());
  }

  // ---- MealFilter and ingredients ----

  @Test
  void anIngredientNarrowsTheListAndPressingItAgainClearsIt() {
    MealFilter filter = MealFilter.of("sop", "vegan", " Tojás ", false, null);

    assertThat(filter.ingredient()).isEqualTo("Tojás");
    assertThat(MealFilter.of(null, null, "x", false, null).active()).isTrue();
    assertThat(MealFilter.of(null, null, "x", false, null).narrows()).isTrue();
    assertThat(MealFilter.of(null, null, null, true, null).narrows()).isFalse();
    assertThat(MealFilter.of(null, null, null, false, null).ingredient()).isEmpty();
    assertThat(filter.hrefToggleIngredient("tojás")).isEqualTo("/meals?q=sop&tag=vegan");
    assertThat(filter.hrefToggleIngredient("Tej"))
        .isEqualTo("/meals?q=sop&tag=vegan&ingredient=Tej");
    assertThat(filter.href()).isEqualTo("/meals?q=sop&tag=vegan&ingredient=Toj%C3%A1s");
    assertThat(filter.hrefToggleTag("vegan")).contains("ingredient=");
    assertThat(filter.hrefSort(MealFilter.NAME)).contains("ingredient=").endsWith("&sort=name");
    assertThat(filter.hrefToggleArchived()).contains("ingredient=").endsWith("&archived=true");
  }

  // ---- IngredientOptions ----

  @Test
  void anAddRowIsOfferedOnlyForATypedNameThatNoSuggestionHas() {
    List<IngredientSuggestion> listed = List.of(new IngredientSuggestion("Tojás", true));

    assertThat(IngredientOptions.of("zzzz", listed).addName()).isEqualTo("zzzz");
    assertThat(IngredientOptions.of("  két   szó ", listed).addName()).isEqualTo("két szó");
    assertThat(IngredientOptions.of("TOJAS", listed).addName()).isNull();
    assertThat(IngredientOptions.of("  ", listed).addName()).isNull();
    assertThat(IngredientOptions.of(null, listed).addName()).isNull();
  }

  @Test
  void theOptionsAreEmptyOnlyWithoutSuggestionsAndWithoutAnAddRow() {
    assertThat(IngredientOptions.of(null, List.of()).empty()).isTrue();
    assertThat(IngredientOptions.of("x", List.of()).empty()).isFalse();
    assertThat(IngredientOptions.of(null, List.of(new IngredientSuggestion("a", false))).empty())
        .isFalse();
  }

  // ---- MealForm ----

  @Test
  void aStoredMealFillsTheFormAndTheTagsBecomeOneText() {
    MealView stored =
        new MealView(
            7,
            "Cake",
            "n",
            "https://x.test",
            List.of("a", "b"),
            List.of(OccasionType.PARTY),
            false,
            3,
            List.of("egg"),
            List.of());

    MealForm form = MealForm.of(stored);

    assertThat(form.editing()).isTrue();
    assertThat(form.version()).isEqualTo(3);
    assertThat(form.tags()).isEqualTo("a, b");
    assertThat(form.ingredients()).containsExactly("egg");
    assertThat(form.has(OccasionType.PARTY)).isTrue();
    assertThat(form.has(OccasionType.OTHER)).isFalse();
  }

  @Test
  void missingNotesAndLinkBecomeEmptyTexts() {
    MealForm form = MealForm.of(meal(1, "Toast"));

    assertThat(form.notes()).isEmpty();
    assertThat(form.recipeUrl()).isEmpty();
  }

  @Test
  void theTypedTagsAreSplitAtCommasAndBlankPiecesDropped() {
    MealForm form =
        new MealForm(null, 0, "x", "", "", " a , ,b,, ", java.util.Set.of(), List.of(), null);

    assertThat(form.details().tags()).containsExactly("a", "b");
    assertThat(MealForm.blank().editing()).isFalse();
    assertThat(MealForm.named("Soup").name()).isEqualTo("Soup");
    assertThat(MealForm.blank().details().tags()).isEmpty();
  }

  @Test
  void ingredientNamesKeepTheirCommasAndOrderAndNoneMeansEmpty() {
    assertThat(MealForm.namesOf(new String[] {"Salt, coarse", "Egg"}))
        .containsExactly("Salt, coarse", "Egg");
    assertThat(MealForm.namesOf(null)).isEmpty();
    MealForm form =
        new MealForm(null, 0, "x", "", "", "", java.util.Set.of(), List.of("Salt, coarse"), null);
    assertThat(form.details().ingredients()).containsExactly("Salt, coarse");
  }

  // ---- MealFormPage and QuickAdd ----

  @Test
  void everyProblemPointsAtItsOwnField() {
    MealForm form = MealForm.blank();

    assertThat(rejection(form, MealProblem.NAME_REQUIRED).error("name")).isNotNull();
    assertThat(rejection(form, MealProblem.NAME_TOO_LONG).error("name")).isNotNull();
    assertThat(rejection(form, MealProblem.NOTES_TOO_LONG).error("notes")).isNotNull();
    assertThat(rejection(form, MealProblem.RECIPE_URL_INVALID).error("recipeUrl")).isNotNull();
    assertThat(rejection(form, MealProblem.TAG_INVALID).error("tags")).isNotNull();
    assertThat(rejection(form, MealProblem.TAG_INVALID).error("name")).isNull();
    assertThat(rejection(form, MealProblem.INGREDIENT_INVALID).error("ingredients")).isNotNull();
    assertThat(rejection(form, MealProblem.RECIPE_LIMIT).error("recipes"))
        .isEqualTo("meal.error.recipes.limit");
    assertThat(rejection(form, MealProblem.RECIPE_UNKNOWN).error("recipes"))
        .isEqualTo("meal.error.recipes.unknown");
    assertThat(rejection(form, MealProblem.RECIPES_UNAVAILABLE).error("recipes"))
        .isEqualTo("meal.error.recipes.unavailable");
    assertThat(form.details().ingredients()).isEmpty();
    assertThat(MealFormPage.of(form).conflict()).isFalse();
    assertThat(MealFormPage.stale(form).conflict()).isTrue();
  }

  private static MealFormPage rejection(MealForm form, MealProblem problem) {
    return MealFormPage.rejected(form, new InvalidMealException(problem));
  }

  @Test
  void theFormPostsAndGoesBackToTheMealWhenEditingOtherwiseToTheList() {
    MealForm editing = MealForm.of(meal(7, "Cake"));

    assertThat(editing.action()).isEqualTo("/meals/7");
    assertThat(editing.backHref()).isEqualTo("/meals/7");
    assertThat(MealForm.blank().action()).isEqualTo("/meals");
    assertThat(MealForm.blank().backHref()).isEqualTo("/meals");
  }

  @Test
  void everyOccasionTypeHasALabelInBothLanguages() throws java.io.IOException {
    for (String bundle : List.of("/messages_hu.properties", "/messages_en.properties")) {
      java.util.Properties labels = new java.util.Properties();
      try (var in = MealPageModelsTest.class.getResourceAsStream(bundle);
          var reader = new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)) {
        labels.load(reader);
      }
      for (OccasionType type : OccasionType.values()) {
        assertThat(labels.getProperty(OccasionLabels.key(type)))
            .as("%s in %s", type, bundle)
            .isNotBlank();
      }
    }
  }

  @Test
  void aQuickAddFormKnowsWhichVariantItIs() {
    assertThat(QuickAdd.empty(QuickAdd.SHEET).inline()).isFalse();
    assertThat(QuickAdd.empty(QuickAdd.BAR).inline()).isTrue();
    assertThat(QuickAdd.variantOf(QuickAdd.SHEET)).isEqualTo(QuickAdd.SHEET);
    assertThat(QuickAdd.variantOf("anything else")).isEqualTo(QuickAdd.BAR);
    assertThat(QuickAdd.variantOf(null)).isEqualTo(QuickAdd.BAR);
  }

  @Test
  void recipeChipsShowTheNameAndKeepTheIdAsTheValue() {
    RecipeFile stew = new RecipeFile("file-id-00001", "Soup.pdf", "application/pdf");
    MealForm form = MealForm.forRecipe(stew);

    assertThat(form.name()).isEqualTo("Soup");
    assertThat(form.recipeChips("Unknown"))
        .containsExactly(
            new hu.lasterbergamot.mealmagician.shared.web.ComboChip("file-id-00001", "Soup.pdf"));
    assertThat(form.details().recipes()).containsExactly(stew);
  }

  @Test
  void aFileWithoutAKnownNameIsAnUnknownChipAndAFormWithoutFilesHasNoChips() {
    MealForm unresolved =
        MealForm.blank().withRecipes(List.of(new RecipeFile("file-id-00002", null, null)));

    assertThat(unresolved.recipeChips("Unknown"))
        .extracting(c -> c.label())
        .containsExactly("Unknown");
    assertThat(MealForm.blank().withRecipes(null).recipeChips("Unknown")).isEmpty();
    assertThat(MealForm.blank().withRecipes(null).details().recipes()).isNull();
  }
}
