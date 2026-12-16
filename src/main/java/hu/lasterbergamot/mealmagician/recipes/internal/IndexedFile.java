package hu.lasterbergamot.mealmagician.recipes.internal;

import java.time.Instant;
import java.util.Set;

/**
 * One file in a folder's list, with what the search needs worked out once when the list was built.
 *
 * @param id the Drive file id (for a shortcut, the id of its target)
 * @param name the file name as Drive shows it (for a shortcut, the shortcut's name)
 * @param mimeType the MIME type of the file
 * @param folderPath the subfolders it sits in below the connected folder, joined with {@code " /
 *     "}; empty for a file directly in the connected folder
 * @param modifiedTime when it was last changed; {@code null} if unknown
 * @param folded the name with accents removed and in lower case, for matching
 * @param words the folded words of the name that are at least three characters long
 */
public record IndexedFile(
    String id,
    String name,
    String mimeType,
    String folderPath,
    Instant modifiedTime,
    String folded,
    Set<String> words) {

  /**
   * Builds an entry and works out its matching forms.
   *
   * @param id the Drive file id
   * @param name the name
   * @param mimeType the MIME type
   * @param folderPath the folder path below the connected folder
   * @param modifiedTime the last change, or {@code null}
   * @return the entry
   */
  public static IndexedFile of(
      String id, String name, String mimeType, String folderPath, Instant modifiedTime) {
    return new IndexedFile(
        id, name, mimeType, folderPath, modifiedTime, Texts.fold(name), Texts.words(name));
  }
}
