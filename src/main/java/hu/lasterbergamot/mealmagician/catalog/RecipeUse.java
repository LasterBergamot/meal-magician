package hu.lasterbergamot.mealmagician.catalog;

/**
 * One place a recipe file is used: the file is linked to this meal. The {@code recipes} module
 * reads the list to show which files are already used and by which meals.
 *
 * @param fileId the Drive file id
 * @param mealId the meal that carries the file
 * @param mealName the meal's name
 * @param archived whether the meal is archived, so a page can mark the use as old
 */
public record RecipeUse(String fileId, long mealId, String mealName, boolean archived) {}
