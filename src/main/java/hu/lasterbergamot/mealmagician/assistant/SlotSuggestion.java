package hu.lasterbergamot.mealmagician.assistant;

/**
 * One suggestion for a single meal slot, with the model's reason for it: a library meal, or a
 * recipe file that has no meal yet (#229), whose meal is made when a member chooses it. The reason
 * is text the model wrote, so a page must escape it like any other user text.
 *
 * @param mealId the library meal, always an active meal of the household (the server checked it);
 *     {@code null} for a recipe
 * @param mealName the meal's current name, or the name a meal made from the recipe would get
 * @param reason one short sentence on why it fits, or {@code null} when the model gave none
 * @param recipeFileId the recipe file, from the household's own folder; {@code null} for a library
 *     meal
 */
public record SlotSuggestion(Long mealId, String mealName, String reason, String recipeFileId) {}
