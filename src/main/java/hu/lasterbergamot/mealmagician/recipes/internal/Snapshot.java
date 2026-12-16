package hu.lasterbergamot.mealmagician.recipes.internal;

import java.time.Instant;
import java.util.Map;

/**
 * An immutable list of the files in one household's connected folder (subfolders included), as it
 * was when it was loaded. Searches read it; nothing changes it, a rebuild makes a new one.
 *
 * @param folderId the connected folder it was built for, so a list of an earlier folder is never
 *     used after the household connects another
 * @param files the files by id, in the order they were found
 * @param checkedAt when the list was loaded from Drive
 * @param validUntil until when it counts as current; after that the next use loads it again
 * @param truncated whether the walk stopped at a limit (files, folders, or how much Drive was asked
 *     for), so some files are missing
 * @param stale whether the last attempt to reload it failed, so this is an older list that is still
 *     served because it is better than nothing
 */
public record Snapshot(
    String folderId,
    Map<String, IndexedFile> files,
    Instant checkedAt,
    Instant validUntil,
    boolean truncated,
    boolean stale) {

  /**
   * Whether the list holds no file. A folder shared a moment ago looks like this for a few minutes.
   *
   * @return {@code true} when empty
   */
  public boolean isEmpty() {
    return files.isEmpty();
  }

  /**
   * The same list after a failed reload: flagged stale and kept until a later time before the next
   * attempt, so a Drive outage does not make every keystroke wait for a timeout.
   *
   * @param retryAt when to try again
   * @return the copy
   */
  Snapshot failedReload(Instant retryAt) {
    return new Snapshot(folderId, files, checkedAt, retryAt, truncated, true);
  }

  /**
   * The same list, marked as out of date now, so the next use reloads it but, if that fails, can
   * still fall back to it.
   *
   * @param now the current time
   * @return the copy
   */
  Snapshot expired(Instant now) {
    return new Snapshot(folderId, files, checkedAt, now, truncated, stale);
  }
}
