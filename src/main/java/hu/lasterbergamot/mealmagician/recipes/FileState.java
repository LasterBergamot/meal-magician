package hu.lasterbergamot.mealmagician.recipes;

/**
 * What the household's recipe folder says about one file a meal is linked to, as {@link
 * RecipeService#check} reports it. A file is only ever flagged, never removed by itself.
 */
public enum FileState {
  /** The file is in the folder (or a subfolder). */
  OK,
  /**
   * The folder was listed completely and the file is not in it: it was deleted, moved or unshared.
   */
  MISSING,
  /**
   * Nobody can tell: no folder is connected, Drive could not be reached, the last list is out of
   * date, the folder has not shown any file yet (a new share takes a few minutes), or the list was
   * cut at its limit. A page must not call such a file missing.
   */
  UNKNOWN
}
