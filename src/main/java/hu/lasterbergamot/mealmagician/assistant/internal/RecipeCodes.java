package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import hu.lasterbergamot.mealmagician.shared.security.TokenCodes;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The short codes by which the model names recipe files in one request (#229). The model never sees
 * a Drive file id; it gets a code from {@link RecipeTools} and puts that code in its answer, and
 * this class turns it back into the file.
 *
 * <p><strong>Only codes handed out in this request count.</strong> The files came from a search of
 * the household's own folder, so a code the model made up, or one it remembers from elsewhere,
 * leads nowhere.
 *
 * <p><strong>A code is a fingerprint of the file id</strong> and not a running number. A follow-up
 * on a draft sends the model its own earlier answers again; with numbers, "r3" in an old answer
 * could be a different file today, and the wrong recipe would end up in the plan. Ten hexadecimal
 * digits make two equal codes in one request practically impossible.
 */
final class RecipeCodes {

  private static final int CODE_LENGTH = 10;

  private final Map<String, RecipeFile> files = new HashMap<>();
  private final Supplier<List<RecipeUse>> uses;

  /**
   * Creates the codes of one request.
   *
   * @param uses reads which meals of the household use which files; asked when an answer is
   *     resolved, so a meal made meanwhile is seen
   */
  RecipeCodes(Supplier<List<RecipeUse>> uses) {
    this.uses = uses;
  }

  /**
   * What a code stands for: the library meal that uses the file, or the file itself when it has no
   * meal yet. Exactly one of the two is set.
   *
   * @param mealId the active library meal, or {@code null}
   * @param file the recipe file without a meal, or {@code null}
   */
  record Choice(Long mealId, RecipeFile file) {}

  /**
   * Hands out the code of a file and remembers it for this request.
   *
   * @param file the file, from the household's own folder or its own draft
   * @return the code, the same for the same file in every request
   */
  String codeOf(RecipeFile file) {
    String code = fingerprint(file.fileId());
    files.put(code, file);
    return code;
  }

  /**
   * Looks up a code the model answered with.
   *
   * @param code the code, may be {@code null} or anything else the model wrote
   * @return the meal or the file; empty when the code was not handed out in this request, when the
   *     file's only meal is archived (it must not come back by itself) or when no meal name can be
   *     made from the file's name
   */
  Optional<Choice> resolve(String code) {
    RecipeFile file = file(code).orElse(null);
    if (file == null) {
      return Optional.empty();
    }
    RecipeUse use = byFile(uses.get()).get(file.fileId());
    if (use != null) {
      return use.archived() ? Optional.empty() : Optional.of(new Choice(use.mealId(), null));
    }
    return file.suggestedMealName().isEmpty()
        ? Optional.empty()
        : Optional.of(new Choice(null, file));
  }

  /**
   * The file behind a code, whether or not a meal uses it.
   *
   * @param code the code, may be {@code null} or anything else the model wrote
   * @return the file; empty when the code was not handed out in this request
   */
  Optional<RecipeFile> file(String code) {
    return Optional.ofNullable(code).map(text -> files.get(text.strip().toLowerCase(Locale.ROOT)));
  }

  /**
   * One meal per used file: an active one if there is any, because an archived meal cannot be
   * planned, and otherwise the first in the list.
   *
   * @param uses the household's recipe uses
   * @return the meal to take for each file id
   */
  static Map<String, RecipeUse> byFile(List<RecipeUse> uses) {
    return uses.stream()
        .collect(
            Collectors.toMap(
                RecipeUse::fileId,
                Function.identity(),
                (first, next) -> first.archived() && !next.archived() ? next : first));
  }

  /**
   * The code of a file id.
   *
   * @param fileId the Drive file id
   * @return ten hexadecimal digits from which the id cannot be read back
   */
  static String fingerprint(String fileId) {
    return TokenCodes.hash(fileId).substring(0, CODE_LENGTH);
  }
}
