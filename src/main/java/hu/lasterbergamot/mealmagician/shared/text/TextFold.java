package hu.lasterbergamot.mealmagician.shared.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Folds text for comparing and searching: blanks collapsed, accents removed and letters in lower
 * case, so "Őszibarack" and " oszibarack " give the same result.
 *
 * <p>It lives in the shared kernel because the catalog (ingredient identity) and the recipes module
 * (matching Drive file names against meal names) must fold the same way, and neither may depend on
 * the other's internals.
 */
public final class TextFold {

  /** The combining accent marks that {@link Normalizer} splits off a letter. */
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");

  private TextFold() {}

  /**
   * Folds a text.
   *
   * @param text any text, not {@code null}
   * @return the text without surrounding blanks, with inner runs of blanks collapsed to one space,
   *     accents removed and in lower case
   */
  public static String fold(String text) {
    String decomposed =
        Normalizer.normalize(text.strip().replaceAll("\\s+", " "), Normalizer.Form.NFD);
    return MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
  }
}
