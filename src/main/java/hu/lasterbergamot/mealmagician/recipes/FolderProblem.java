package hu.lasterbergamot.mealmagician.recipes;

/** Why a folder could not be connected as the household's recipe folder. */
public enum FolderProblem {
  /** The text is neither a Drive folder link nor a folder id. */
  LINK_INVALID,
  /**
   * Drive does not show the folder to the app: it is not shared with the app's account, or the
   * share has not arrived yet (it takes a few minutes), or the id does not exist. The three cannot
   * be told apart, and the page says so.
   */
  NOT_SHARED,
  /** The id belongs to a file, not a folder. */
  NOT_A_FOLDER,
  /**
   * The folder's Drive owner is not the person connecting it. Without this check anybody who knew a
   * folder's link could list its file names.
   */
  NOT_YOURS,
  /** The folder is already connected, to this or another household. */
  TAKEN,
  /** Drive could not be asked just now; trying again later may work. */
  UNAVAILABLE
}
