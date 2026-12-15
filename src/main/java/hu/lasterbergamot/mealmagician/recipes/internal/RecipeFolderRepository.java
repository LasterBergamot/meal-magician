package hu.lasterbergamot.mealmagician.recipes.internal;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence for {@code recipe_folder}. The household id is the primary key, so every lookup is
 * scoped to one household by construction; there is no query by folder id.
 */
interface RecipeFolderRepository extends JpaRepository<RecipeFolderEntity, Long> {}
