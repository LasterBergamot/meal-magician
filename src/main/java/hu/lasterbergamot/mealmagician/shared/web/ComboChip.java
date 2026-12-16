package hu.lasterbergamot.mealmagician.shared.web;

import java.util.Collection;
import java.util.List;

/**
 * One chip of the combobox ({@code ui/_combobox}): the {@code value} the form posts and the {@code
 * label} the person reads.
 *
 * <p>The two differ for recipe files: the browser posts only the Drive file id (a name or a link
 * from a browser is never trusted), while the chip shows the file's name. For an ingredient the
 * posted text and the shown text are the same.
 *
 * @param value what the hidden input carries to the server
 * @param label what the chip shows and what a screen reader reads
 */
public record ComboChip(String value, String label) {

  /**
   * A chip whose value and label are the same text, as an ingredient's.
   *
   * @param text the ingredient name
   * @return the chip
   */
  public static ComboChip of(String text) {
    return new ComboChip(text, text);
  }

  /**
   * Chips for a list of texts that are both value and label, in the same order.
   *
   * @param texts the ingredient names
   * @return one chip per text
   */
  public static List<ComboChip> ofAll(Collection<String> texts) {
    return texts.stream().map(ComboChip::of).toList();
  }
}
