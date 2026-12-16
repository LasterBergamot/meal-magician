/**
 * The household's recipe folder in Google Drive (PLAN.md D34, Phase 8): connecting it, listing and
 * searching its files, and telling the meal library which files exist. This package is the module's
 * public API; everything else goes in {@code internal}.
 *
 * <p>{@link hu.lasterbergamot.mealmagician.recipes.RecipeService} is the entry point. The module
 * stores only a <em>link</em> to each file: Drive alone decides who can open a file. It reads what
 * is in a file only when a person asks for that one file, and keeps nothing of it (#231). All
 * households share their folders with the same app account, so a Drive answer is never
 * household-safe by itself: the index starts at the household's own folder, and every text match is
 * dropped unless its id is in that index.
 *
 * <p>The module depends on {@code catalog} (it implements {@code catalog.RecipeFileLookup} and
 * refreshes the file names stored on meals), {@code household}, {@code identity} and {@code
 * shared}; only {@code assistant} depends on it (the recipe search of #229, reading a recipe in
 * #231). It is <strong>off by default</strong> ({@code mm.recipes.enabled=false}): then the app
 * needs no Google credentials, the quiet fragments answer 204 and every other {@code /recipes/**}
 * route answers 404.
 *
 * <p>Public exceptions: {@link hu.lasterbergamot.mealmagician.recipes.FolderRefusedException} (a
 * folder cannot be connected, with the reason as a {@link
 * hu.lasterbergamot.mealmagician.recipes.FolderProblem}) and {@link
 * hu.lasterbergamot.mealmagician.recipes.RecipesDisabledException} (the switch is off, 404). Drive
 * being unreachable is {@code catalog.RecipesUnavailableException}.
 */
@ApplicationModule(displayName = "Recipes")
package hu.lasterbergamot.mealmagician.recipes;

import org.springframework.modulith.ApplicationModule;
