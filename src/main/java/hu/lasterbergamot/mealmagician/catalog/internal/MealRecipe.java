package hu.lasterbergamot.mealmagician.catalog.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One Drive recipe file on one meal. The row also carries the household, which the composite
 * foreign key in the migration checks against the meal, so a link can never cross households. The
 * name and type are a copy of what Drive reported, so a meal page needs no call to Drive.
 *
 * <p>The file id and name are household data: never log them.
 */
@Entity
@Table(name = "meal_recipe")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealRecipe {

  @EmbeddedId private MealRecipeKey id;

  @Column(name = "household_id", nullable = false, updatable = false)
  private long householdId;

  @Column(nullable = false)
  private String name;

  @Column(name = "mime_type", nullable = false)
  private String mimeType;

  @Column(nullable = false)
  private int position;

  /**
   * Creates a link between a meal and a Drive file.
   *
   * @param householdId the household the meal belongs to
   * @param mealId the meal
   * @param file the already cleaned file
   * @param position its place among the meal's files, from 0
   */
  public MealRecipe(long householdId, long mealId, RecipeFile file, int position) {
    this.id = new MealRecipeKey(mealId, file.fileId());
    this.householdId = householdId;
    this.name = file.name();
    this.mimeType = file.mimeType();
    this.position = position;
  }

  /**
   * Changes the copied name, for the periodic refresh from Drive.
   *
   * @param newName the already cleaned name
   */
  public void rename(String newName) {
    this.name = newName;
  }

  /**
   * Moves the file to another place among the meal's files.
   *
   * @param newPosition the new place, from 0
   */
  public void moveTo(int newPosition) {
    this.position = newPosition;
  }

  /**
   * The file as the pages see it.
   *
   * @return the public value of this link
   */
  public RecipeFile toFile() {
    return new RecipeFile(id.getFileId(), name, mimeType);
  }
}
