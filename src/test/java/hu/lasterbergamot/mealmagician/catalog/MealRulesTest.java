package hu.lasterbergamot.mealmagician.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** The input rules, without a database: every refusal names the problem it reports. */
class MealRulesTest {

  @Test
  void aNameIsTrimmed() {
    assertThat(MealRules.name("  Lentil soup ")).isEqualTo("Lentil soup");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\t\n"})
  void aBlankNameIsRequired(String name) {
    assertThatThrownBy(() -> MealRules.name(name))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.NAME_REQUIRED);
  }

  @Test
  void aNameOfExactlyTheMaximumLengthIsAccepted() {
    String longest = "x".repeat(MealRules.NAME_MAX);

    assertThat(MealRules.name(longest)).isEqualTo(longest);
  }

  @Test
  void aNameOneCharacterTooLongIsRefused() {
    assertThatThrownBy(() -> MealRules.name("x".repeat(MealRules.NAME_MAX + 1)))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.NAME_TOO_LONG);
  }

  @Test
  void blankNotesAreStoredAsNoNotes() {
    assertThat(MealRules.notes(null)).isNull();
    assertThat(MealRules.notes("   ")).isNull();
  }

  @Test
  void notesAreTrimmed() {
    assertThat(MealRules.notes("  Use the red lentils. ")).isEqualTo("Use the red lentils.");
  }

  @Test
  void notesOneCharacterTooLongAreRefused() {
    assertThatThrownBy(() -> MealRules.notes("x".repeat(MealRules.NOTES_MAX + 1)))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.NOTES_TOO_LONG);
  }

  @Test
  void blankRecipeLinkIsStoredAsNoLink() {
    assertThat(MealRules.recipeUrl(null)).isNull();
    assertThat(MealRules.recipeUrl("  ")).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://example.com/lentil",
        "http://example.com/lentil",
        "HTTPS://example.com/lentil"
      })
  void webLinksAreAccepted(String link) {
    assertThat(MealRules.recipeUrl("  " + link + " ")).isEqualTo(link);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "javascript:alert(1)",
        "data:text/html,hello",
        "ftp://example.com/file",
        "example.com/lentil",
        "not a link",
        "https:///no-host",
        "https://"
      })
  void linksThatAreNotWebAddressesAreRefused(String link) {
    assertThatThrownBy(() -> MealRules.recipeUrl(link))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.RECIPE_URL_INVALID);
  }

  @Test
  void aLinkTooLongIsRefusedEvenIfItIsWeb() {
    String link = "https://example.com/" + "x".repeat(MealRules.RECIPE_URL_MAX);

    assertThatThrownBy(() -> MealRules.recipeUrl(link))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.RECIPE_URL_INVALID);
  }

  @Test
  void aNullTagListMeansNoTags() {
    assertThat(MealRules.tags(null)).isEmpty();
  }

  @Test
  void tagNamesAreCleanedAndRepeatsWithDifferentCaseAreOneTag() {
    var tags = MealRules.tags(List.of("  Quick   soup ", "VEGAN", "quick soup", "vegan"));

    assertThat(tags)
        .containsExactly(
            java.util.Map.entry("quick soup", "Quick soup"), java.util.Map.entry("vegan", "VEGAN"));
  }

  @Test
  void aTagNameOfExactlyTheMaximumLengthIsAccepted() {
    String longest = "x".repeat(MealRules.TAG_MAX);

    assertThat(MealRules.tagName(longest)).isEqualTo(longest);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"  "})
  void aBlankTagNameIsRefused(String name) {
    assertThatThrownBy(() -> MealRules.tagName(name))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.TAG_INVALID);
  }

  @Test
  void aTagNameOneCharacterTooLongIsRefused() {
    assertThatThrownBy(() -> MealRules.tagName("x".repeat(MealRules.TAG_MAX + 1)))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.TAG_INVALID);
  }

  @Test
  void aBlankTagInTheListIsRefused() {
    assertThatThrownBy(() -> MealRules.tags(Arrays.asList("vegan", null)))
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.TAG_INVALID);
  }

  @Test
  void tagKeyIgnoresCaseAndSpacing() {
    assertThat(MealRules.tagKey("  Quick   SOUP ")).isEqualTo("quick soup");
  }

  @Test
  void aBlankSearchTextMeansNoNameFilter() {
    assertThat(MealRules.namePattern(null)).isNull();
    assertThat(MealRules.namePattern("  ")).isNull();
  }

  @Test
  void aSearchTextBecomesACaseInsensitiveContainsPattern() {
    assertThat(MealRules.namePattern("  Soup ")).isEqualTo("%soup%");
  }

  @Test
  void wildcardsAndTheEscapeCharacterInTheSearchTextAreEscaped() {
    assertThat(MealRules.namePattern("50% _ wow!")).isEqualTo("%50!% !_ wow!!%");
  }

  @Test
  void occasionTypesAreDistinctAndInEnumOrder() {
    assertThat(
            MealRules.occasionTypes(
                java.util.Arrays.asList(
                    OccasionType.OTHER, null, OccasionType.BIRTHDAY, OccasionType.OTHER)))
        .containsExactly(OccasionType.BIRTHDAY, OccasionType.OTHER);
  }

  @Test
  void noOccasionTypesMeansAnEmptySet() {
    assertThat(MealRules.occasionTypes(null)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"Tojás", "tojas", " TOJÁS ", "TOJAS"})
  void spellingsOfOneIngredientShareAKey(String typed) {
    assertThat(MealRules.ingredientKey(typed)).isEqualTo("tojas");
  }

  @Test
  void theIngredientKeyFoldsHungarianLettersAndSpacing() {
    assertThat(MealRules.ingredientKey("Őszibarack")).isEqualTo("oszibarack");
    assertThat(MealRules.ingredientKey("  Fejes   KÁPOSZTA ")).isEqualTo("fejes kaposzta");
    assertThat(MealRules.ingredientKey("űÜöÖ")).isEqualTo("uuoo");
  }

  @Test
  void aNullIngredientListMeansNoIngredients() {
    assertThat(MealRules.ingredients(null)).isEmpty();
  }

  @Test
  void ingredientsAreCleanedAndRepeatsIgnoringCaseAndAccentsAreOne() {
    var ingredients =
        MealRules.ingredients(List.of("  Tojás ", "tojas", "  vörös   lencse", "liszt"));

    assertThat(ingredients)
        .containsExactly(
            java.util.Map.entry("tojas", "Tojás"),
            java.util.Map.entry("voros lencse", "vörös lencse"),
            java.util.Map.entry("liszt", "liszt"));
  }

  @Test
  void anIngredientNameOfExactlyTheMaximumLengthIsAccepted() {
    String longest = "x".repeat(MealRules.INGREDIENT_MAX);

    assertThat(MealRules.ingredientName(longest)).isEqualTo(longest);
  }

  @Test
  void anIngredientNameOneCharacterTooLongIsRefused() {
    assertIngredientInvalid(
        () -> MealRules.ingredientName("x".repeat(MealRules.INGREDIENT_MAX + 1)));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\t"})
  void aBlankIngredientNameIsRefused(String name) {
    assertIngredientInvalid(() -> MealRules.ingredientName(name));
  }

  @Test
  void aListWithABlankIngredientIsRefused() {
    assertIngredientInvalid(() -> MealRules.ingredients(Arrays.asList("liszt", null)));
  }

  @Test
  void thirtyIngredientsAreAcceptedAndThirtyOneAreRefused() {
    List<String> thirty =
        java.util.stream.IntStream.rangeClosed(1, 30).mapToObj(i -> "i" + i).toList();
    List<String> thirtyOne =
        java.util.stream.IntStream.rangeClosed(1, 31).mapToObj(i -> "i" + i).toList();

    assertThat(MealRules.ingredients(thirty)).hasSize(30);
    assertIngredientInvalid(() -> MealRules.ingredients(thirtyOne));
  }

  @Test
  void repeatsDoNotCountTowardsTheMostIngredientsPerMeal() {
    List<String> repeated = new java.util.ArrayList<>();
    for (int i = 0; i < 40; i++) {
      repeated.add(i % 2 == 0 ? "Tojás" : "tojas");
    }

    assertThat(MealRules.ingredients(repeated)).hasSize(1);
  }

  @Test
  void keyPatternsEscapeWildcardsAndAnchorTheEnd() {
    assertThat(MealRules.keyPattern("50%_!")).isEqualTo("%50!%!_!!%");
    assertThat(MealRules.keyPrefixPattern("tojas")).isEqualTo("tojas%");
  }

  private static void assertIngredientInvalid(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOf(InvalidMealException.class)
        .extracting(e -> ((InvalidMealException) e).problem())
        .isEqualTo(MealProblem.INGREDIENT_INVALID);
  }

  // ---- recipe files ----

  private static RecipeFile recipe(String id) {
    return new RecipeFile(id, "Name " + id, "application/pdf");
  }

  private static MealProblem recipeProblem(Runnable action) {
    return ((InvalidMealException)
            assertThatThrownBy(action::run).isInstanceOf(InvalidMealException.class).actual())
        .problem();
  }

  @Test
  void noRecipeListMeansLeaveTheFilesAlone() {
    assertThat(MealRules.recipes(null)).isNull();
    assertThat(MealRules.recipes(List.of())).isEmpty();
  }

  @Test
  void recipesAreDistinctByIdInTheOrderGiven() {
    List<RecipeFile> cleaned =
        MealRules.recipes(
            List.of(recipe("bbbbbbbbbb"), recipe("aaaaaaaaaa"), recipe("bbbbbbbbbb")));

    assertThat(cleaned).extracting(RecipeFile::fileId).containsExactly("bbbbbbbbbb", "aaaaaaaaaa");
  }

  @Test
  void tenFilesAreAcceptedAndAnEleventhIsRefused() {
    List<RecipeFile> ten =
        java.util.stream.IntStream.range(0, 10).mapToObj(i -> recipe("file-id-0" + i)).toList();
    List<RecipeFile> eleven = new java.util.ArrayList<>(ten);
    eleven.add(recipe("file-id-10"));

    assertThat(MealRules.recipes(ten)).hasSize(10);
    assertThat(recipeProblem(() -> MealRules.recipes(eleven))).isEqualTo(MealProblem.RECIPE_LIMIT);
    // Repeats do not count towards the limit.
    assertThat(
            MealRules.recipes(java.util.stream.Stream.concat(ten.stream(), ten.stream()).toList()))
        .hasSize(10);
  }

  @Test
  void anIdThatIsNotADriveIdOrAMissingEntryIsUnknown() {
    assertThat(recipeProblem(() -> MealRules.recipes(List.of(recipe("short")))))
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
    assertThat(recipeProblem(() -> MealRules.recipes(Arrays.asList((RecipeFile) null))))
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
    assertThat(recipeProblem(() -> MealRules.recipeFile(recipe(null))))
        .isEqualTo(MealProblem.RECIPE_UNKNOWN);
  }

  @Test
  void aRecipeNameAndTypeAreCutAndMissingOnesBecomeEmpty() {
    RecipeFile cut =
        MealRules.recipeFile(new RecipeFile("file-id-aaaaaa", "n".repeat(301), "m".repeat(151)));
    RecipeFile missing = MealRules.recipeFile(new RecipeFile("file-id-aaaaaa", null, null));

    assertThat(cut.name()).hasSize(300);
    assertThat(cut.mimeType()).hasSize(150);
    assertThat(missing.name()).isEmpty();
    assertThat(missing.mimeType()).isEmpty();
  }

  @Test
  void aRefreshedNameIsCutAndABlankOneIsIgnored() {
    assertThat(MealRules.recipeName("x".repeat(301))).hasSize(300);
    assertThat(MealRules.recipeName("New.pdf")).isEqualTo("New.pdf");
    assertThat(MealRules.recipeName("  ")).isNull();
    assertThat(MealRules.recipeName(null)).isNull();
  }
}
