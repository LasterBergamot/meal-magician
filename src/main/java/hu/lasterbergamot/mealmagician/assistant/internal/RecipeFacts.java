package hu.lasterbergamot.mealmagician.assistant.internal;

import java.util.List;

/**
 * The fixed shape of the model's answer about one recipe (#231). Untrusted until {@link
 * RecipeReader} has cleaned it: the model has read a file that may try to steer it.
 *
 * @param ingredients the main ingredients, or {@code null} when the model left them out
 * @param tags a few tags, or {@code null} when the model left them out
 */
record RecipeFacts(List<String> ingredients, List<String> tags) {}
