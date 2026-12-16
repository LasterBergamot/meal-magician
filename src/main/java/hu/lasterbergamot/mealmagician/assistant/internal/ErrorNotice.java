package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException;
import hu.lasterbergamot.mealmagician.recipes.RecipeContent;
import hu.lasterbergamot.mealmagician.shared.web.ViewContext;

/**
 * An error the assistant sheet shows as an alert (plan-ui-redesign.md Appendix D.3, step 5). The
 * member's text is kept in the form beside it, so the person can try again.
 *
 * @param kind the {@code ui/_alert} kind: {@code warning} for the spend cap, {@code danger} for an
 *     unavailable model or a draft that cannot be accepted
 * @param messageKey the message bundle key of the sentence
 * @param dish the dish the sentence names, or {@code null}; a file name, so escaped like user text
 * @param retry whether the alert carries a "Try again" button that sends the same form again
 */
public record ErrorNotice(String kind, String messageKey, String dish, boolean retry) {

  /**
   * A notice about no dish in particular.
   *
   * @param kind the {@code ui/_alert} kind
   * @param messageKey the message bundle key of the sentence
   * @param retry whether the alert carries a "Try again" button
   */
  public ErrorNotice(String kind, String messageKey, boolean retry) {
    this(kind, messageKey, null, retry);
  }

  /**
   * The sentence in the member's language.
   *
   * @param ctx the view context, which knows the language
   * @return the sentence, with the dish filled in when there is one
   */
  public String text(ViewContext ctx) {
    return dish == null ? ctx.t(messageKey) : ctx.t(messageKey, dish);
  }

  /**
   * The household's monthly allowance is used up; trying again would not help.
   *
   * @return the notice
   */
  public static ErrorNotice cap() {
    return new ErrorNotice("warning", "assistant.error.cap", false);
  }

  /**
   * The model failed, timed out or answered with something unusable; trying again may help.
   *
   * @return the notice
   */
  public static ErrorNotice unavailable() {
    return new ErrorNotice("danger", "assistant.error.unavailable", true);
  }

  /**
   * The draft cannot be written into the plan right now.
   *
   * @return the notice
   */
  public static ErrorNotice acceptRefused() {
    return new ErrorNotice("danger", "assistant.error.accept", false);
  }

  /**
   * A suggested recipe cannot become a meal; nothing was written.
   *
   * @param problem what went wrong, with the dish's name when it is known
   * @return the notice
   */
  public static ErrorNotice recipe(RecipeSuggestionException problem) {
    String key =
        switch (problem.reason()) {
          case UNAVAILABLE -> "assistant.recipe.unavailable";
          case GONE ->
              problem.dish() == null ? "assistant.recipe.gone" : "assistant.recipe.gone.named";
          case ARCHIVED -> "assistant.recipe.archived";
        };
    return new ErrorNotice("danger", key, problem.dish(), false);
  }

  /**
   * A recipe file could not be read (#231); the meal form is unchanged.
   *
   * @param reason why
   * @return the notice, without a "Try again" button: it would submit the meal form around it
   */
  public static ErrorNotice unreadable(RecipeContent.Reason reason) {
    String key =
        switch (reason) {
          case MISSING -> "assistant.fill.missing";
          case UNSUPPORTED -> "assistant.fill.unsupported";
          case TOO_LARGE -> "assistant.fill.too-large";
          case BLOCKED -> "assistant.fill.blocked";
          case DAMAGED -> "assistant.fill.damaged";
          case UNAVAILABLE -> "assistant.fill.unavailable";
        };
    return new ErrorNotice("warning", key, false);
  }
}
