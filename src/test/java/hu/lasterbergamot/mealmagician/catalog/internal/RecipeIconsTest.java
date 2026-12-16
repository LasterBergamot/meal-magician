package hu.lasterbergamot.mealmagician.catalog.internal;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.catalog.RecipeKind;
import hu.lasterbergamot.mealmagician.shared.web.IconName;
import org.junit.jupiter.api.Test;

/** Every kind of recipe file has an icon, and the four kinds with their own look get it. */
class RecipeIconsTest {

  @Test
  void eachKindHasItsIcon() {
    assertThat(RecipeIcons.of(RecipeKind.IMAGE)).isEqualTo(IconName.IMAGE);
    assertThat(RecipeIcons.of(RecipeKind.SPREADSHEET)).isEqualTo(IconName.TABLE);
    assertThat(RecipeIcons.of(RecipeKind.DOCUMENT)).isEqualTo(IconName.FILE_TEXT);
    assertThat(RecipeIcons.of(RecipeKind.PDF)).isEqualTo(IconName.FILE_TEXT);
    assertThat(RecipeIcons.of(RecipeKind.OTHER)).isEqualTo(IconName.BOOK);
  }
}
