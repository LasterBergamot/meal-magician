package hu.lasterbergamot.mealmagician.recipes.internal;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Text helpers for matching names: folding (so "tejfol" finds "Tejföl" and "leves" finds
 * "Húsleves") and splitting into words.
 */
final class Texts {

  /** The shortest word that counts when two names are compared, and the shortest text search. */
  static final int MIN_WORD = 3;

  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}\\p{N}]+");

  private Texts() {}

  /**
   * Lower-cases a text and removes its accents, so a person who types without accents (on a phone,
   * "tejfol") still matches the accented name. Hungarian {@code ő} and {@code ű} lose their double
   * accent the same way as {@code á} loses its acute.
   *
   * @param text any text
   * @return the folded text
   */
  static String fold(String text) {
    String lower = text.toLowerCase(Locale.ROOT);
    return MARKS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
  }

  /**
   * The folded words of a text that are at least {@link #MIN_WORD} characters long, in order and
   * without repeats.
   *
   * @param text any text
   * @return the words; empty when there is none that long
   */
  static Set<String> words(String text) {
    Set<String> words = new LinkedHashSet<>();
    for (String word : NOT_LETTERS.split(fold(text))) {
      if (word.length() >= MIN_WORD) {
        words.add(word);
      }
    }
    return words;
  }
}
