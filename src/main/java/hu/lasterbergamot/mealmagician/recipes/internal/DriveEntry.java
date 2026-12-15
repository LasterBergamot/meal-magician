package hu.lasterbergamot.mealmagician.recipes.internal;

import java.time.Instant;

/**
 * One item inside a folder, as the folder walk needs it.
 *
 * @param id the Drive id
 * @param name the name as Drive shows it
 * @param mimeType the MIME type; {@link #FOLDER} for a folder, {@link #SHORTCUT} for a shortcut
 * @param parentId the id of the listed folder this item sits in; empty if Drive named none of them
 * @param modifiedTime when it was last changed; {@code null} if Drive did not say
 * @param shortcutTargetId for a shortcut, the id of the item it points to; empty otherwise
 * @param shortcutTargetMimeType for a shortcut, the MIME type of its target; empty otherwise
 */
public record DriveEntry(
    String id,
    String name,
    String mimeType,
    String parentId,
    Instant modifiedTime,
    String shortcutTargetId,
    String shortcutTargetMimeType) {

  /** The MIME type Drive gives every folder. */
  public static final String FOLDER = "application/vnd.google-apps.folder";

  /** The MIME type Drive gives every shortcut. */
  public static final String SHORTCUT = "application/vnd.google-apps.shortcut";

  /**
   * Whether this item is a folder.
   *
   * @return {@code true} for a folder
   */
  public boolean isFolder() {
    return FOLDER.equals(mimeType);
  }

  /**
   * Whether this item is a shortcut to something else.
   *
   * @return {@code true} for a shortcut
   */
  public boolean isShortcut() {
    return SHORTCUT.equals(mimeType);
  }
}
