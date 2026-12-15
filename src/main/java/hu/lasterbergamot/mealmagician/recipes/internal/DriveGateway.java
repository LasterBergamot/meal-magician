package hu.lasterbergamot.mealmagician.recipes.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The one door to Google Drive. Every call is a metadata read: file contents are never downloaded.
 * There are two implementations, {@link GoogleDriveGateway} (the real one) and {@link
 * FakeDriveGateway} (the {@code fake-drive} profile, for tests and demos).
 *
 * <p>Every failure (Drive unreachable, a timeout, an unexpected status, an unreadable answer) is a
 * {@link hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException} whose message holds
 * the status at most, never an id, a name, a query or an address, because the application logs such
 * messages and the repository is public.
 *
 * <p><b>All households share their folders with the same app account</b>, so what Drive returns is
 * never household-safe by itself: callers must keep only what is inside the household's own folder.
 */
public interface DriveGateway {

  /**
   * Looks one item up by id.
   *
   * @param id the Drive id
   * @return the item, or empty when Drive answers "not found", which is also what it says about a
   *     folder that is not shared with the app
   * @throws hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException if Drive fails
   */
  Optional<DriveFolder> folder(String id);

  /**
   * Lists the items directly inside the given folders. The call may be cut after more items than
   * the module's limits allow, which the caller notices and reports as a truncated list.
   *
   * @param parentIds the folders to list; any number
   * @return their children, trashed ones excluded
   * @throws hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException if Drive fails
   */
  List<DriveEntry> children(Collection<String> parentIds);

  /**
   * Asks Google which files contain the text (names included). The answer covers <em>every</em>
   * file the app's account can see, in every household's folder, so it must be filtered by the
   * caller. The search text goes to Google.
   *
   * @param text the words to look for, not escaped
   * @return the ids of matching files; at most a few thousand
   * @throws hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException if Drive fails
   */
  Set<String> textMatches(String text);

  /**
   * Whether the person owns the folder. The real gateway compares addresses; the fake accepts
   * whoever connects its demo folders.
   *
   * @param folder the folder as {@link #folder} returned it
   * @param email the address of the person connecting it
   * @return {@code true} when the person may connect it
   */
  default boolean isOwnedBy(DriveFolder folder, String email) {
    return folder.ownedBy(email);
  }
}
