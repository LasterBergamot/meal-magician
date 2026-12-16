package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RecipeFilterTest {

  @Test
  void aMissingTextBecomesBlankAndTheTextIsTrimmed() {
    assertThat(RecipeFilter.of(null, false).q()).isEmpty();
    assertThat(RecipeFilter.of("  leves ", false).q()).isEqualTo("leves");
  }

  @Test
  void itIsActiveWhenThereIsTextOrTheSwitchIsOn() {
    assertThat(RecipeFilter.of("", false).active()).isFalse();
    assertThat(RecipeFilter.of("leves", false).active()).isTrue();
    assertThat(RecipeFilter.of(null, true).active()).isTrue();
  }

  @Test
  void theAddressKeepsTheTextAndLeavesDefaultsOut() {
    assertThat(RecipeFilter.of("", false).href()).isEqualTo("/recipes");
    assertThat(RecipeFilter.of("húsleves & kömény", false).href())
        .isEqualTo("/recipes?q=h%C3%BAsleves%20%26%20k%C3%B6m%C3%A9ny");
    assertThat(RecipeFilter.of("leves", true).href()).isEqualTo("/recipes?q=leves&unlinked=true");
  }

  @Test
  void togglingFlipsTheSwitchAndKeepsTheText() {
    assertThat(RecipeFilter.of("leves", false).hrefToggleUnlinked())
        .isEqualTo("/recipes?q=leves&unlinked=true");
    assertThat(RecipeFilter.of("leves", true).hrefToggleUnlinked()).isEqualTo("/recipes?q=leves");
  }

  @Test
  void clearingDropsEverything() {
    assertThat(RecipeFilter.of("leves", true).hrefClear()).isEqualTo("/recipes");
  }
}
