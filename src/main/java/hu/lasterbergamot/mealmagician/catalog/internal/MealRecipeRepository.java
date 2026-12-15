package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Persistence for the Drive recipe files on meals. Every query is scoped by household. */
public interface MealRecipeRepository extends JpaRepository<MealRecipe, MealRecipeKey> {

  /**
   * The files of one meal in the order they were added.
   *
   * @param householdId the household the meal belongs to
   * @param mealId the meal
   * @return its links ordered by position; empty for a meal without files
   */
  @Query(
      """
      select mr from MealRecipe mr
      where mr.id.mealId = :mealId and mr.householdId = :householdId
      order by mr.position
      """)
  List<MealRecipe> findLinks(long householdId, long mealId);

  /**
   * Every meal's files in one household, for the library list (one query, not one per meal).
   *
   * @param householdId the household
   * @return the links ordered by meal, then position
   */
  @Query(
      """
      select mr from MealRecipe mr
      where mr.householdId = :householdId
      order by mr.id.mealId, mr.position
      """)
  List<MealRecipe> findOfHousehold(long householdId);

  /**
   * The links to some files, wherever they are used, for refreshing their names.
   *
   * @param householdId the household
   * @param fileIds the Drive file ids, not empty
   * @return the links of those files on any meal of the household
   */
  @Query(
      """
      select mr from MealRecipe mr
      where mr.householdId = :householdId and mr.id.fileId in :fileIds
      """)
  List<MealRecipe> findByFiles(long householdId, Collection<String> fileIds);

  /**
   * Which meal uses which file, for the recipe overview.
   *
   * @param householdId the household
   * @return one row per file and meal, ordered by meal name then id then position
   */
  @Query(
      """
      select new hu.lasterbergamot.mealmagician.catalog.RecipeUse(
          mr.id.fileId, m.id, m.name, m.archived)
      from MealRecipe mr join Meal m on m.id = mr.id.mealId and m.householdId = mr.householdId
      where mr.householdId = :householdId
      order by lower(m.name), m.id, mr.position
      """)
  List<RecipeUse> findUses(long householdId);
}
