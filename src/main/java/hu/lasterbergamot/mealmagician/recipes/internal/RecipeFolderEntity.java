package hu.lasterbergamot.mealmagician.recipes.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The one Drive folder a household connected as its recipe folder: a row of {@code recipe_folder}
 * (V16), keyed by the household. The folder id is unique across households, so the database itself
 * refuses to connect one folder twice.
 *
 * <p>The folder id and name are household data: never log them.
 */
@Entity
@Table(name = "recipe_folder")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class RecipeFolderEntity {

  @Id
  @Column(name = "household_id")
  private long householdId;

  @Column(name = "folder_id", nullable = false)
  private String folderId;

  @Column(nullable = false)
  private String name;

  @Column(name = "connected_by")
  private Long connectedBy;

  @Column(name = "connected_at", nullable = false)
  private Instant connectedAt;

  /**
   * Creates the row for a household's first folder.
   *
   * @param householdId the household
   * @param folderId the Drive folder id
   * @param name the folder's name, cut to the column size by the caller
   * @param connectedBy the person who connected it
   * @param connectedAt when
   */
  RecipeFolderEntity(
      long householdId, String folderId, String name, long connectedBy, Instant connectedAt) {
    this.householdId = householdId;
    reconnect(folderId, name, connectedBy, connectedAt);
  }

  /**
   * Points the household at another folder (the owner connected a new one).
   *
   * @param newFolderId the Drive folder id
   * @param newName the folder's name
   * @param by the person who connected it
   * @param at when
   */
  void reconnect(String newFolderId, String newName, long by, Instant at) {
    this.folderId = newFolderId;
    this.name = newName;
    this.connectedBy = by;
    this.connectedAt = at;
  }
}
