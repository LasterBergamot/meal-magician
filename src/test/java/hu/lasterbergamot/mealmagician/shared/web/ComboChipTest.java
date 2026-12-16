package hu.lasterbergamot.mealmagician.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** A chip that is just text has the same value and label. */
class ComboChipTest {

  @Test
  void aTextChipHasTheSameValueAndLabel() {
    assertThat(ComboChip.of("tojás")).isEqualTo(new ComboChip("tojás", "tojás"));
  }

  @Test
  void aListOfTextsKeepsItsOrder() {
    assertThat(ComboChip.ofAll(List.of("b", "a")))
        .containsExactly(ComboChip.of("b"), ComboChip.of("a"));
  }
}
