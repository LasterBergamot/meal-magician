package hu.lasterbergamot.mealmagician.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The recipe file value: its link, its kind, the meal name it suggests and its id check. */
class RecipeFileTest {

  private static RecipeFile named(String name) {
    return new RecipeFile("file-id-aaaaaa", name, "application/pdf");
  }

  @Test
  void theLinkIsBuiltFromTheIdOnly() {
    assertThat(named("x").href()).isEqualTo("https://drive.google.com/open?id=file-id-aaaaaa");
    assertThat(RecipeFile.LINK_BASE).startsWith("https://drive.google.com/");
  }

  @Test
  void theKindFollowsTheMimeType() {
    assertThat(named("x").kind()).isEqualTo(RecipeKind.PDF);
    assertThat(new RecipeFile("file-id-aaaaaa", "x", "image/png").kind())
        .isEqualTo(RecipeKind.IMAGE);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          nagyi_sutije.jpg      | nagyi sutije
          Lecsó                 | Lecsó
          1.5 l leves.pdf       | 1.5 l leves
          Töltött  káposzta.DOCX| Töltött káposzta
          recept.final          | recept.final
          .pdf                  |
          """)
  void aSuggestedMealNameDropsAKnownExtensionAndTidiesTheRest(String fileName, String expected) {
    assertThat(named(fileName).suggestedMealName()).isEqualTo(expected == null ? "" : expected);
  }

  @Test
  void aSuggestedMealNameIsCutAtTwoHundredCharacters() {
    assertThat(named("a".repeat(250) + ".pdf").suggestedMealName()).hasSize(200);
    assertThat(named("a".repeat(199) + " b" + ".pdf").suggestedMealName()).hasSize(199);
  }

  @Test
  void aFileWithoutANameSuggestsNothing() {
    assertThat(named(null).suggestedMealName()).isEmpty();
  }

  @Test
  void realLookingIdsPass() {
    assertThat(RecipeFile.isValidId("1AbC_def-GHI")).isTrue();
    assertThat(RecipeFile.isValidId("a".repeat(10))).isTrue();
    assertThat(RecipeFile.isValidId("a".repeat(128))).isTrue();
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "short", "with space1234", "quote'quote1", "../etc/pwd1"})
  void oddIdsAreRefused(String id) {
    assertThat(RecipeFile.isValidId(id)).isFalse();
  }

  @Test
  void anIdOfOneHundredTwentyNineCharactersIsRefused() {
    assertThat(RecipeFile.isValidId("a".repeat(129))).isFalse();
  }
}
