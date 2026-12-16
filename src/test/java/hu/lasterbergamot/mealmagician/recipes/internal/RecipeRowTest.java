package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import hu.lasterbergamot.mealmagician.recipes.RecipeHit;
import hu.lasterbergamot.mealmagician.shared.web.IconName;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RecipeRowTest {

  private static RecipeRow row(String mime, List<RecipeUse> uses) {
    return new RecipeRow(
        new RecipeHit(new RecipeFile("file-id-1234", "Leves", mime), "", false), uses);
  }

  @ParameterizedTest
  @CsvSource({
    "application/pdf, FILE_TEXT",
    "application/vnd.google-apps.document, FILE_TEXT",
    "application/vnd.google-apps.spreadsheet, TABLE",
    "image/jpeg, IMAGE",
    "application/zip, BOOK"
  })
  void theIconFollowsTheKindOfFile(String mime, IconName icon) {
    assertThat(row(mime, List.of()).icon()).isEqualTo(icon);
  }

  @Test
  void aFileIsLinkedWhenAnyMealUsesIt() {
    RecipeUse archived = new RecipeUse("file-id-1234", 7, "Régi leves", true);

    assertThat(row("application/pdf", List.of()).linked()).isFalse();
    assertThat(row("application/pdf", List.of(archived)).linked()).isTrue();
  }

  @Test
  void theMakeMealAddressCarriesTheFileId() {
    assertThat(row("application/pdf", List.of()).makeMealHref())
        .isEqualTo("/meals/new?recipe=file-id-1234");
  }
}
