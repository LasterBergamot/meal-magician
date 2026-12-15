package hu.lasterbergamot.mealmagician.recipes;

import java.util.List;

/**
 * The answer to a search. A failed Drive call never turns into "nothing found": the matches that
 * could be worked out are returned and the flags say what is missing.
 *
 * @param hits the matching files, best first, at most the requested limit
 * @param textSearchFailed {@code true} when searching inside the files did not work (Drive failed),
 *     so only name matches are listed
 * @param connected whether the household has a recipe folder at all
 * @param unavailable {@code true} when the folder's file list could not be loaded and no older list
 *     exists, so nothing could be searched
 */
public record RecipeSearchResult(
    List<RecipeHit> hits, boolean textSearchFailed, boolean connected, boolean unavailable) {}
