package hu.lasterbergamot.mealmagician.recipes;

import java.time.Instant;

/**
 * What the folder page shows about the household's recipe folder.
 *
 * @param account the address of the app's Drive account that the owner shares the folder with;
 *     empty when not configured
 * @param connected whether a folder is connected
 * @param folderName the connected folder's name as it was when connected; {@code null} if none
 * @param fileCount how many files the list holds; 0 when none is connected or the list could not be
 *     loaded
 * @param checkedAt when the list was last loaded from Drive; {@code null} if never
 * @param truncated whether the list was cut at its limit, so some files are missing from it
 * @param available {@code false} when Drive could not be reached for the list (an older list may
 *     still be shown); {@code true} when nothing is connected
 */
public record FolderStatus(
    String account,
    boolean connected,
    String folderName,
    int fileCount,
    Instant checkedAt,
    boolean truncated,
    boolean available) {}
