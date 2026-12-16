package hu.lasterbergamot.mealmagician.assistant.internal;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * What the model must answer with for a one-slot suggestion: up to three library meals or recipes,
 * as JSON. Spring AI's {@code BeanOutputConverter} turns this record into the schema in the prompt,
 * so the description texts are instructions to the model, in English. Nothing in it is trusted:
 * {@link DraftGenerator} checks every id against the household's active meals and cleans every
 * reason.
 *
 * @param picks the suggested meals, best first
 */
public record SlotProposal(
    @JsonPropertyDescription("At most 3 library meals or recipes that suit the slot, best first")
        List<Pick> picks) {

  /**
   * One suggestion: a library meal ({@code mealId}) or a recipe without a meal ({@code recipe}).
   *
   * @param mealId the id of a meal that a tool returned, or {@code null} for a recipe
   * @param reason one short sentence on why it suits the slot, in the member's language
   * @param recipe the code of a recipe file without a meal, or {@code null}
   */
  public record Pick(
      @JsonPropertyDescription("Id of a library meal returned by a tool; null for a recipe")
          Long mealId,
      @JsonPropertyDescription("One short sentence on why it suits this slot") String reason,
      @JsonPropertyDescription(
              "The code of a recipe file that searchRecipes returned and no meal uses; otherwise"
                  + " null")
          String recipe) {}
}
