package hu.lasterbergamot.mealmagician.recipes.internal;

import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of {@code recipe_folder}. Each method is its own short transaction: the Drive
 * calls around them (looking the folder up before connecting) happen outside any transaction, so a
 * slow Drive never holds a database connection.
 */
@Component
public class RecipeFolderStore {

  private final RecipeFolderRepository folders;

  /**
   * Creates the store.
   *
   * @param folders persistence for the table
   */
  RecipeFolderStore(RecipeFolderRepository folders) {
    this.folders = folders;
  }

  /**
   * The household's connected folder, if it has one.
   *
   * @param householdId the household
   * @return the folder, or empty
   */
  @Transactional(readOnly = true)
  public Optional<ConnectedFolder> find(long householdId) {
    return folders
        .findById(householdId)
        .map(row ->
            new ConnectedFolder(
                row.getHouseholdId(), row.getFolderId(), row.getName(), row.getConnectedAt()));
  }

  /**
   * Connects a folder, replacing the household's earlier one if there is one.
   *
   * @param householdId the household
   * @param folderId the Drive folder id
   * @param name the folder's name
   * @param userId the person connecting it
   * @param now the current time
   * @throws org.springframework.dao.DataIntegrityViolationException if another household has
   *     already connected this folder (the unique key {@code uq_recipe_folder_folder}); the caller
   *     turns it into {@code FolderProblem.TAKEN}
   */
  @Transactional
  public void connect(long householdId, String folderId, String name, long userId, Instant now) {
    folders
        .findById(householdId)
        .ifPresentOrElse(
            row -> row.reconnect(folderId, name, userId, now),
            () -> folders.save(new RecipeFolderEntity(householdId, folderId, name, userId, now)));
    // Flush now so a unique-key clash surfaces here, not at commit.
    folders.flush();
  }

  /**
   * Removes the household's connected folder. Meals keep the files they already link to.
   *
   * @param householdId the household
   */
  @Transactional
  public void disconnect(long householdId) {
    folders.deleteById(householdId);
  }
}
