package hu.lasterbergamot.mealmagician.recipes.internal;

/**
 * What Drive says about one item that a person pasted as a folder link: enough to decide whether it
 * can be connected.
 *
 * <p>The owner address is personal data: never log it and never put it in an exception message.
 *
 * @param id the Drive id
 * @param name the item's name
 * @param ownerEmail the address of the item's Drive owner; empty when Drive did not say (for
 *     example an item on a shared drive)
 * @param folder whether the item is a folder
 */
public record DriveFolder(String id, String name, String ownerEmail, boolean folder) {

  /**
   * Compares the owner with an address: trimmed and ignoring upper and lower case, because Google
   * addresses are not case sensitive and a pasted or stored one may carry blanks.
   *
   * @param email the address of the person connecting the folder
   * @return {@code true} when both are present and equal
   */
  public boolean ownedBy(String email) {
    return !ownerEmail.isBlank()
        && email != null
        && ownerEmail.strip().equalsIgnoreCase(email.strip());
  }
}
