package hu.lasterbergamot.mealmagician.shared.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The shared folding rule, without a database. */
class TextFoldTest {

  @Test
  void removesAccentsLowerCasesAndCollapsesBlanks() {
    assertThat(TextFold.fold("  Őszibarack   LEVES ")).isEqualTo("oszibarack leves");
  }

  @Test
  void aTextWithoutAccentsIsOnlyLowerCased() {
    assertThat(TextFold.fold("Tojas")).isEqualTo("tojas");
  }
}
