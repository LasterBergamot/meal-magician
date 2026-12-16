package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextsTest {

  @Test
  void foldingRemovesAccentsAndCase() {
    assertThat(Texts.fold("Tejföl Őszibarack ŰRLAP Húsleves"))
        .isEqualTo("tejfol oszibarack urlap husleves");
  }

  @Test
  void wordsKeepOnlyThreeLettersOrMoreWithoutRepeats() {
    assertThat(Texts.words("Hús-leves, a és Leves 2")).containsExactly("hus", "leves");
  }

  @Test
  void aTextWithNoLongWordHasNoWords() {
    assertThat(Texts.words("a b")).isEmpty();
  }
}
