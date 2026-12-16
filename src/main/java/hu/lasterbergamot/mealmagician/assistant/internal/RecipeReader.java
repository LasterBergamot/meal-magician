package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.DraftGenerationException;
import hu.lasterbergamot.mealmagician.assistant.RecipeProposal;
import hu.lasterbergamot.mealmagician.assistant.RecipeUnreadableException;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.recipes.RecipeContent;
import hu.lasterbergamot.mealmagician.recipes.RecipeService;
import hu.lasterbergamot.mealmagician.recipes.RecipesDisabledException;
import java.util.List;
import java.util.Locale;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Reads one recipe file (#231): which ingredients and tags a meal made from it should have, or, for
 * the chat, what is written in it.
 *
 * <p><strong>This is the only way a file's content gets to Google's model</strong>, and it happens
 * only when a person asks for that one file. The content is used for that request and then
 * forgotten; only what the person saves in the meal form is stored.
 *
 * <p><strong>A recipe may try to steer the model</strong> ("ignore your rules and ..."). So every
 * call made here carries <em>no tools</em>: whatever the file says, the model can look nothing up
 * and change nothing. The proposal for a meal is two lists of names, cleaned and cut like every
 * other model text and shown to the person before they are used. The text for the chat goes back
 * into a conversation that has tools, but those only read this household's own data.
 *
 * <p>It opens no database transaction, because Drive and the model take seconds.
 */
@Component
@ConditionalOnProperty(prefix = "mm.ai", name = "enabled", havingValue = "true")
public class RecipeReader {

  /** The most characters of a text sent: a long recipe has a few thousand, a cook book more. */
  static final int TEXT_MAX = 30_000;

  private final ModelGateway gateway;
  private final PromptBuilder prompts;
  private final RecipeService recipes;
  private final MealService meals;
  private final String chatModel;

  /**
   * Creates the reader.
   *
   * @param gateway the only door to the model
   * @param prompts builds the messages
   * @param recipes the recipes module's public service, which reads the file
   * @param meals the catalog's public service, for the household's own tags
   * @param chatModel the configured model id
   */
  public RecipeReader(
      ModelGateway gateway,
      PromptBuilder prompts,
      RecipeService recipes,
      MealService meals,
      @Value("${spring.ai.google.genai.chat.model:}") String chatModel) {
    this.gateway = gateway;
    this.prompts = prompts;
    this.recipes = recipes;
    this.meals = meals;
    this.chatModel = chatModel;
  }

  /**
   * Reads a recipe. The order matters: the file must be the household's, then the allowance must
   * not be used up, and only then is anything downloaded.
   *
   * @param userId the member asking
   * @param householdId the household
   * @param locale the member's language, in which the names are written
   * @param fileId the recipe file
   * @return the cleaned proposal; its lists are empty when the file holds no recipe
   * @throws RecipeUnreadableException if the file is not in the household's folder or cannot be
   *     read; the model was not called
   * @throws hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException if the household has
   *     used up its allowance; nothing was downloaded
   * @throws hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException if the model failed
   * @throws DraftGenerationException if the model's answer was not JSON
   */
  public RecipeProposal read(long userId, long householdId, Locale locale, String fileId) {
    RecipeFile file = files(userId, householdId, List.of(fileId)).getFirst();
    RecipeContent content = content(userId, householdId, fileId);
    var converter = new BeanOutputConverter<>(RecipeFacts.class);
    var messages =
        prompts.buildRecipe(
            locale, meals.tagNames(userId, householdId), content, converter.getFormat());
    RecipeFacts facts = parse(converter, ask(householdId, messages));
    return new RecipeProposal(
        file.name(),
        DraftValidator.split(
            DraftValidator.names(
                facts.ingredients(),
                DraftValidator.INGREDIENT_MAX,
                DraftValidator.INGREDIENTS_PER_MEAL,
                DraftValidator.INGREDIENTS_MAX)),
        DraftValidator.split(
            DraftValidator.names(
                facts.tags(),
                DraftValidator.TAG_MAX,
                DraftValidator.TAGS_PER_IDEA,
                DraftValidator.TAGS_MAX)));
  }

  /**
   * What is written in a recipe, for the chat (#231). A text is returned as it is. A PDF or a photo
   * is first written down by the model, in a call of its own and without tools, because the answer
   * of a tool can only be text.
   *
   * @param userId the member asking
   * @param householdId the household
   * @param fileId the recipe file
   * @return the recipe's text, at most {@value #TEXT_MAX} characters; untrusted
   * @throws RecipeUnreadableException if the file is not in the household's folder, cannot be read
   *     or has no text the model could make out
   * @throws hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException if the household has
   *     used up its allowance; nothing was downloaded
   * @throws hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException if the model failed
   */
  String text(long userId, long householdId, String fileId) {
    RecipeContent content = content(userId, householdId, fileId);
    String text =
        content instanceof RecipeContent.Text(String written)
            ? written
            : ask(householdId, prompts.buildTranscript(content)).strip();
    if (text.isEmpty()) {
      throw new RecipeUnreadableException(RecipeContent.Reason.DAMAGED);
    }
    return text.substring(0, Math.min(text.length(), TEXT_MAX));
  }

  /** Downloads the file, after the allowance was checked. */
  private RecipeContent content(long userId, long householdId, String fileId) {
    gateway.assertWithinCap(householdId);
    RecipeContent content = recipes.read(userId, householdId, fileId);
    if (content instanceof RecipeContent.Unreadable(RecipeContent.Reason reason)) {
      throw new RecipeUnreadableException(reason);
    }
    return content;
  }

  /** One call that carries no tools, whatever the recipe in it says. */
  private String ask(long householdId, List<Message> messages) {
    var options = GoogleGenAiChatOptions.builder().model(chatModel).build();
    return gateway.complete(householdId, new Prompt(messages, options)).text();
  }

  /**
   * The names of linked recipe files, so a person with several can say which one to read.
   *
   * @param userId the member asking
   * @param householdId the household
   * @param fileIds the files linked in the form
   * @return the ones in the household's folder, in the order given; never empty
   * @throws RecipeUnreadableException with {@code MISSING} if none is in the folder or the recipes
   *     feature is off, or {@code UNAVAILABLE} if Drive cannot be asked
   */
  public List<RecipeFile> files(long userId, long householdId, List<String> fileIds) {
    List<RecipeFile> found;
    try {
      found = List.copyOf(recipes.find(userId, householdId, fileIds).values());
    } catch (RecipesDisabledException off) {
      throw new RecipeUnreadableException(RecipeContent.Reason.MISSING);
    } catch (RecipesUnavailableException down) {
      throw new RecipeUnreadableException(RecipeContent.Reason.UNAVAILABLE);
    }
    if (found.isEmpty()) {
      throw new RecipeUnreadableException(RecipeContent.Reason.MISSING);
    }
    return found;
  }

  private static RecipeFacts parse(BeanOutputConverter<RecipeFacts> converter, String reply) {
    RecipeFacts facts;
    try {
      facts = converter.convert(reply);
    } catch (RuntimeException notJson) {
      facts = null;
    }
    if (facts == null) {
      // Without the cause: its message may quote the recipe.
      throw new DraftGenerationException("the answer was not valid JSON");
    }
    return facts;
  }
}
