package hu.lasterbergamot.mealmagician.recipes;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;

/**
 * One file the search or the folder list found.
 *
 * @param file the file as the meal library stores it (id, name, type)
 * @param folderPath the subfolders the file sits in below the connected folder, joined with {@code
 *     " / "}; empty for a file directly in the connected folder
 * @param byText {@code true} when the name does not match and Google found the word inside the
 *     file's text
 */
public record RecipeHit(RecipeFile file, String folderPath, boolean byText) {}
