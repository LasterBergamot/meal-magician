package hu.lasterbergamot.mealmagician.recipes.internal;

import java.time.Instant;

/**
 * A household's connected Drive folder as the service sees it.
 *
 * @param householdId the household
 * @param folderId the Drive folder id (household data: never log it)
 * @param name the folder's name when it was connected
 * @param connectedAt when it was connected
 */
public record ConnectedFolder(
    long householdId, String folderId, String name, Instant connectedAt) {}
