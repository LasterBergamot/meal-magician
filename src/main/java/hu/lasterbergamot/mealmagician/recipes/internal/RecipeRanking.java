package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.recipes.RecipeHit;
import java.text.Collator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Orders the files of a list for the search. Pure functions over a {@link Snapshot}; no Drive call.
 *
 * <p>Names are matched after folding ({@link Texts#fold}). Ranking: a name that starts with the
 * query, then one that contains it, then files Google found by their text; ties by name in
 * Hungarian alphabetical order (so {@code Á} sorts next to {@code A} and {@code cs} after {@code
 * c}).
 */
public final class RecipeRanking {

  private RecipeRanking() {}

  /**
   * A new Hungarian collator. {@link Collator} instances are not meant to be shared between
   * threads, so every search makes its own; it is cheap.
   *
   * @return a collator for names
   */
  static Collator collator() {
    return Collator.getInstance(Locale.forLanguageTag("hu"));
  }

  /**
   * The files whose name holds the query, best first: names starting with it, then names containing
   * it.
   *
   * @param snapshot the household's list
   * @param query the typed text, not yet folded, not blank
   * @return the matches, not limited
   */
  public static List<RecipeHit> byName(Snapshot snapshot, String query) {
    String folded = Texts.fold(query.strip());
    Collator collator = collator();
    List<IndexedFile> starts = new ArrayList<>();
    List<IndexedFile> contains = new ArrayList<>();
    for (IndexedFile file : snapshot.files().values()) {
      if (file.folded().startsWith(folded)) {
        starts.add(file);
      } else if (file.folded().contains(folded)) {
        contains.add(file);
      }
    }
    List<RecipeHit> hits = new ArrayList<>();
    hits.addAll(sorted(starts, collator, false));
    hits.addAll(sorted(contains, collator, false));
    return hits;
  }

  /**
   * The files Google found inside their text that are also in the household's list and not already
   * listed by name. <b>This is where another household's files are dropped</b>: an id that is not
   * in the list (it belongs to some other folder the app can see) is ignored.
   *
   * @param snapshot the household's list
   * @param matchedIds ids Google returned, for every folder the app account can see
   * @param alreadyListed ids of the name matches, to leave out
   * @return the text matches in name order
   */
  public static List<RecipeHit> byText(
      Snapshot snapshot, Collection<String> matchedIds, Set<String> alreadyListed) {
    List<IndexedFile> found = new ArrayList<>();
    for (String id : matchedIds) {
      IndexedFile file = snapshot.files().get(id);
      if (file != null && !alreadyListed.contains(id)) {
        found.add(file);
      }
    }
    return sorted(found, collator(), true);
  }

  /**
   * Files that look related to a meal: they share at least one word of three or more letters with
   * its name (a word of one contained in a word of the other counts, so "leves" and "húsleves"
   * share), the most shared words first. If nothing is shared, the most recently changed files.
   *
   * @param snapshot the household's list
   * @param mealName the meal's name; may be blank
   * @param limit the most files to return
   * @return the suggestions, best first
   */
  public static List<RecipeHit> similarTo(Snapshot snapshot, String mealName, int limit) {
    Set<String> mealWords = Texts.words(mealName == null ? "" : mealName);
    Collator collator = collator();
    List<Scored> scored = new ArrayList<>();
    for (IndexedFile file : snapshot.files().values()) {
      int shared = 0;
      for (String mealWord : mealWords) {
        if (file.words().stream()
            .anyMatch(word -> word.contains(mealWord) || mealWord.contains(word))) {
          shared++;
        }
      }
      if (shared > 0) {
        scored.add(new Scored(file, shared));
      }
    }
    if (scored.isEmpty()) {
      return snapshot.files().values().stream()
          .sorted(
              Comparator.comparing(
                      IndexedFile::modifiedTime,
                      Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
                  .thenComparing(IndexedFile::name, collator))
          .limit(limit)
          .map(file -> hit(file, false))
          .toList();
    }
    return scored.stream()
        .sorted(
            Comparator.comparingInt(Scored::shared)
                .reversed()
                .thenComparing(entry -> entry.file().name(), collator))
        .limit(limit)
        .map(entry -> hit(entry.file(), false))
        .toList();
  }

  /**
   * Every file in the list, grouped by folder and then by name, for the folder overview.
   *
   * @param snapshot the household's list
   * @return all files in a stable order
   */
  public static List<RecipeHit> all(Snapshot snapshot) {
    Collator collator = collator();
    return snapshot.files().values().stream()
        .sorted(
            Comparator.comparing(IndexedFile::folderPath, collator)
                .thenComparing(IndexedFile::name, collator))
        .map(file -> hit(file, false))
        .toList();
  }

  private static List<RecipeHit> sorted(
      List<IndexedFile> files, Collator collator, boolean byText) {
    return files.stream()
        .sorted(Comparator.comparing(IndexedFile::name, collator))
        .map(file -> hit(file, byText))
        .toList();
  }

  private static RecipeHit hit(IndexedFile file, boolean byText) {
    return new RecipeHit(
        new RecipeFile(file.id(), file.name(), file.mimeType()), file.folderPath(), byText);
  }

  private record Scored(IndexedFile file, int shared) {}
}
