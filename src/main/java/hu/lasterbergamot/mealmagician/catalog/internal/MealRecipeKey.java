package hu.lasterbergamot.mealmagician.catalog.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The composite primary key of a {@link MealRecipe}: one meal and one Drive file. JPA needs it as
 * its own type, and it must be {@link Serializable} with equal values for equal links.
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealRecipeKey implements Serializable {

  private static final long serialVersionUID = 1L;

  @Column(name = "meal_id", nullable = false, updatable = false)
  private long mealId;

  @Column(name = "file_id", nullable = false, updatable = false)
  private String fileId;

  /**
   * Creates the key of one link.
   *
   * @param mealId the meal
   * @param fileId the Drive file id
   */
  public MealRecipeKey(long mealId, String fileId) {
    this.mealId = mealId;
    this.fileId = fileId;
  }
}
