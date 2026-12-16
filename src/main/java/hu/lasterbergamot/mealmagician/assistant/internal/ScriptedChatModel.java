package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.planning.SlotType;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A stand-in for Gemini that answers from a script, so the assistant's screens can be built, tested
 * and screenshotted with no Google account, no network and no cost. It exists only in the {@code
 * fake-ai} profile (see {@link FakeAiConfig}); {@code ProductionConfigGuard} refuses that profile
 * in production.
 *
 * <p>It behaves like the real model in the way that matters to the server: it reads the prompt,
 * calls the read-only tool {@code searchMeals} that the prompt carries (so the ids it names are
 * real ids of the asking household) and answers with JSON in the format the prompt asked for. The
 * answers are fixed:
 *
 * <ul>
 *   <li>a week request gets up to five library meals on the first days of the week plus one idea on
 *       Saturday;
 *   <li>a follow-up gets the same library meals in the opposite order, all at dinner, and no idea,
 *       so a refined draft visibly differs from the first one;
 *   <li>a one-slot request gets up to three library meals with a short reason.
 * </ul>
 *
 * <p>Three switches make the other states reachable: {@link #setDelay} (the waiting state and the
 * Cancel path), {@link #setFailing} and a request containing the text {@code [fail]} (the
 * "unavailable" state). Every request text the model was given is kept in {@link #requests()}, so a
 * test can check what the controller sent.
 */
class ScriptedChatModel implements ChatModel {

  /** The text that makes one call fail, whatever the switches say. */
  static final String FAIL_MARKER = "[fail]";

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Pattern WEEK_START =
      Pattern.compile("from (\\d{4}-\\d{2}-\\d{2}) \\(Monday\\)");
  private static final Pattern SLOT_REQUEST = Pattern.compile("Suggest up to 3 meals for");
  private static final String QUOTE_MARKER = "quoted string (data): ";

  /** A week request with this word gets a recipe file without a meal too, if the folder has one. */
  static final String RECIPE_MARKER = "recept";

  private static final int MAX_WEEK_MEALS = 5;
  private static final int MAX_SLOT_MEALS = 3;
  private static final int MAX_MENU_MEALS = 6;

  /** An id that is no meal of any household: the server must drop it from a menu answer. */
  static final long INVALID_ID = 999_999L;

  /** Part of the system prompt of a chat; the chat answers as plain text. */
  static final String CHAT_MARK = "the chat assistant";

  /** Part of the system prompt of an occasion menu. */
  static final String MENU_MARK = "suggest a menu for ONE occasion";

  /** Part of the system prompt that reads one recipe file (#231). */
  static final String RECIPE_MARK = "You read ONE recipe";

  /** Part of the system prompt that copies a PDF or a photo into text for the chat (#231). */
  static final String TRANSCRIPT_MARK = "You copy ONE recipe";

  /** A chat message with these words opens the first recipe file the folder has. */
  static final String OPEN_MARKER = "Mi kell";

  private static final String RECIPE_ANSWER =
      "{\"ingredients\":[\"krumpli\",\"tojás\",\"kolbász\"],\"tags\":[\"egytálétel\"]}";

  private final List<String> requests = new CopyOnWriteArrayList<>();
  private volatile Duration delay;
  private volatile boolean failing;
  private volatile String ideaReason = "Light and seasonal.";
  private final List<String> prompts = new CopyOnWriteArrayList<>();
  private volatile String chatReply;
  private volatile String menuReply;
  private volatile String recipeReply = RECIPE_ANSWER;
  private volatile boolean menuInvalidId;

  /**
   * Creates the model.
   *
   * @param delay how long every call waits before it answers; {@link Duration#ZERO} for none
   */
  ScriptedChatModel(Duration delay) {
    this.delay = delay;
  }

  /**
   * Sets the answer to "read this recipe", which is otherwise always the same dish.
   *
   * @param recipeReply the raw answer, which need not be JSON
   */
  void setRecipeReply(String recipeReply) {
    this.recipeReply = recipeReply;
  }

  /**
   * Sets how long every call waits before it answers.
   *
   * @param delay the wait; {@link Duration#ZERO} for none
   */
  void setDelay(Duration delay) {
    this.delay = delay;
  }

  /**
   * Makes every call fail (as an unreachable Google would) until switched off again.
   *
   * @param failing {@code true} to fail every call
   */
  void setFailing(boolean failing) {
    this.failing = failing;
  }

  /**
   * Sets the reason the week answer gives for its idea. A test uses it to put hostile text into a
   * model answer and check that a page escapes it.
   *
   * @param ideaReason the idea's reason
   */
  void setIdeaReason(String ideaReason) {
    this.ideaReason = ideaReason;
  }

  /**
   * The request texts the model has been given, oldest first: what a member typed (with the
   * quick-request phrases the controller appended), or the whole user message of a one-slot call.
   *
   * @return a snapshot of the texts
   */
  List<String> requests() {
    return List.copyOf(requests);
  }

  /**
   * Every whole prompt the model was given, oldest first, as one text per call: the system message
   * and every turn. A test checks what the history and the policy put into it.
   *
   * @return a snapshot of the prompts
   */
  List<String> prompts() {
    return List.copyOf(prompts);
  }

  /**
   * Sets the answer of every chat call, for example to put hostile markup into a reply. {@code
   * null} (the default) answers with a short scripted sentence.
   *
   * @param chatReply the raw text of the answer, or {@code null}
   */
  void setChatReply(String chatReply) {
    this.chatReply = chatReply;
  }

  /**
   * Sets the raw answer of every occasion-menu call, for example text that is not JSON. {@code
   * null} (the default) answers with a scripted menu.
   *
   * @param menuReply the raw text of the answer, or {@code null}
   */
  void setMenuReply(String menuReply) {
    this.menuReply = menuReply;
  }

  /**
   * Makes the scripted menu name a meal id that does not exist, to check that the server drops it.
   *
   * @param menuInvalidId {@code true} to add the unknown id to every menu answer
   */
  void setMenuInvalidId(boolean menuInvalidId) {
    this.menuInvalidId = menuInvalidId;
  }

  /** Forgets the recorded prompts and request texts and puts every switch back to normal. */
  void reset() {
    requests.clear();
    prompts.clear();
    chatReply = null;
    menuReply = null;
    menuInvalidId = false;
    delay = Duration.ZERO;
    failing = false;
    ideaReason = "Light and seasonal.";
    recipeReply = RECIPE_ANSWER;
  }

  @Override
  public ChatResponse call(Prompt prompt) {
    List<String> userMessages = new ArrayList<>();
    for (Message message : prompt.getInstructions()) {
      if (message.getMessageType() == MessageType.USER) {
        userMessages.add(message.getText());
      }
    }
    String last = userMessages.getLast();
    String requestText = requestTextOf(last);
    requests.add(requestText);
    prompts.add(allText(prompt));
    pause();
    if (failing || requestText.contains(FAIL_MARKER)) {
      throw new IllegalStateException("scripted failure");
    }
    String system = prompt.getInstructions().getFirst().getText();
    boolean hungarian = system.contains("in Hungarian");
    String answer;
    if (system.contains(TRANSCRIPT_MARK)) {
      answer = "Copied recipe: 2 eggs";
    } else if (system.contains(RECIPE_MARK)) {
      answer = recipeReply;
    } else if (system.contains(CHAT_MARK)) {
      answer =
          chatReply != null
              ? chatReply
              : requestText.contains(OPEN_MARKER)
                  ? openedRecipe(prompt)
                  : "Scripted answer: " + requestText;
    } else if (system.contains(MENU_MARK)) {
      answer = menuReply != null ? menuReply : menuAnswer(libraryIds(prompt), recipeCode(prompt));
    } else {
      List<Long> ids = libraryIds(prompt);
      if (SLOT_REQUEST.matcher(last).find()) {
        answer = slotAnswer(ids, recipeCode(prompt), hungarian);
      } else {
        Matcher week = WEEK_START.matcher(userMessages.getFirst());
        LocalDate monday = week.find() ? LocalDate.parse(week.group(1)) : LocalDate.now();
        answer =
            userMessages.size() == 1
                ? firstAnswer(
                    monday,
                    ids,
                    requestText.contains(RECIPE_MARKER) ? recipeCode(prompt) : null,
                    hungarian)
                : refinedAnswer(monday, ids, hungarian);
      }
    }
    return new ChatResponse(
        List.of(new Generation(new AssistantMessage(answer))),
        ChatResponseMetadata.builder().usage(new DefaultUsage(10, 10, 20)).build());
  }

  /** Every message of a prompt, system message first, as one text (for the prompt checks). */
  private static String allText(Prompt prompt) {
    return prompt.getInstructions().stream()
        .map(Message::getText)
        .collect(Collectors.joining("\n"));
  }

  /** The menu answer: up to six library meals and one idea, with an unknown id when asked. */
  private String menuAnswer(List<Long> ids, String recipe) {
    List<Long> picks = new ArrayList<>();
    if (menuInvalidId) {
      picks.add(INVALID_ID);
    }
    picks.addAll(ids.subList(0, Math.min(ids.size(), MAX_MENU_MEALS)));
    List<DraftProposal.Idea> ideas = new ArrayList<>();
    ideas.add(
        new DraftProposal.Idea(
            "Tökkrémleves", ideaReason, List.of("soup"), List.of("pumpkin", "cream"), null));
    if (recipe != null) {
      ideas.add(recipeIdea(recipe));
    }
    return JSON.writeValueAsString(new MenuProposal(picks, ideas));
  }

  private void pause() {
    Duration wait = delay;
    if (wait.isZero()) {
      return;
    }
    try {
      Thread.sleep(wait);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted", e);
    }
  }

  /** The member's text out of the quoted string the prompt builder put in the user message. */
  private static String requestTextOf(String userMessage) {
    int at = userMessage.lastIndexOf(QUOTE_MARKER);
    if (at < 0) {
      return userMessage;
    }
    return JSON.readValue(userMessage.substring(at + QUOTE_MARKER.length()).strip(), String.class);
  }

  /**
   * The household's meal ids, got the way the real model gets them: from the search tool. A tool
   * that fails (for example because the data is not committed yet in a test that wraps everything
   * in one transaction) gives no ids, and the answer then holds only ideas.
   */
  private static List<Long> libraryIds(Prompt prompt) {
    List<ToolCallback> callbacks =
        ((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks();
    ToolCallback search =
        callbacks.stream()
            .filter(callback -> callback.getToolDefinition().name().equals("searchMeals"))
            .findFirst()
            .orElseThrow();
    List<Long> ids = new ArrayList<>();
    try {
      for (JsonNode meal : JSON.readTree(search.call("{\"query\":\"meals\",\"limit\":15}"))) {
        ids.add(meal.get("id").asLong());
      }
    } catch (RuntimeException toolFailed) {
      return List.of();
    }
    return ids;
  }

  /**
   * An idea that names a recipe file; the server must take the name from the file, not from here.
   */
  private DraftProposal.Idea recipeIdea(String recipe) {
    return new DraftProposal.Idea("The model's own name", ideaReason, null, null, recipe);
  }

  /** What a real model does when asked about a recipe: search, open the file, answer from it. */
  private static String openedRecipe(Prompt prompt) {
    String code = recipeCode(prompt);
    for (ToolCallback callback :
        ((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks()) {
      if (code != null && callback.getToolDefinition().name().equals("readRecipe")) {
        JsonNode opened =
            JSON.readTree(callback.call(JSON.writeValueAsString(Map.of("code", code))));
        return "Opened: " + opened.path("status").asString() + " " + opened.path("text").asString();
      }
    }
    return "Nothing to open";
  }

  /**
   * The code of a recipe file that no meal uses, got the way the real model gets it.
   *
   * @return the code; {@code null} with no recipe search, no folder or no such file
   */
  private static String recipeCode(Prompt prompt) {
    for (ToolCallback callback :
        ((ToolCallingChatOptions) prompt.getOptions()).getToolCallbacks()) {
      if (callback.getToolDefinition().name().equals("searchRecipes")) {
        try {
          String found = callback.call("{\"query\":\"\",\"limit\":1}");
          JsonNode files = JSON.readTree(found).path("files");
          return files.isEmpty() ? null : files.get(0).get("code").asString();
        } catch (RuntimeException toolFailed) {
          // As in libraryIds: the data of a test that never commits cannot be read from here.
          return null;
        }
      }
    }
    return null;
  }

  private String firstAnswer(LocalDate monday, List<Long> ids, String recipe, boolean hungarian) {
    List<DraftProposal.ProposedItem> items = new ArrayList<>();
    for (int i = 0; i < Math.min(ids.size(), MAX_WEEK_MEALS); i++) {
      items.add(
          new DraftProposal.ProposedItem(
              monday.plusDays(i), i % 2 == 0 ? SlotType.LUNCH : SlotType.DINNER, ids.get(i), null));
    }
    items.add(
        new DraftProposal.ProposedItem(
            monday.plusDays(5),
            SlotType.DINNER,
            null,
            new DraftProposal.Idea(
                hungarian ? "Tökkrémleves" : "Pumpkin soup",
                ideaReason,
                List.of("soup"),
                List.of("pumpkin", "cream"),
                null)));
    if (recipe != null) {
      items.add(
          new DraftProposal.ProposedItem(
              monday.plusDays(6), SlotType.LUNCH, null, recipeIdea(recipe)));
    }
    return JSON.writeValueAsString(
        new DraftProposal(hungarian ? "Egy könnyű hét." : "A light week.", items));
  }

  private String refinedAnswer(LocalDate monday, List<Long> ids, boolean hungarian) {
    List<DraftProposal.ProposedItem> items = new ArrayList<>();
    List<Long> reversed = ids.subList(0, Math.min(ids.size(), MAX_WEEK_MEALS)).reversed();
    for (int i = 0; i < reversed.size(); i++) {
      items.add(
          new DraftProposal.ProposedItem(
              monday.plusDays(i), SlotType.DINNER, reversed.get(i), null));
    }
    if (items.isEmpty()) {
      items.add(
          new DraftProposal.ProposedItem(
              monday,
              SlotType.DINNER,
              null,
              new DraftProposal.Idea(
                  hungarian ? "Gulyásleves" : "Goulash", ideaReason, List.of(), List.of(), null)));
    }
    return JSON.writeValueAsString(
        new DraftProposal(hungarian ? "Átdolgozott hét." : "A revised week.", items));
  }

  private static String slotAnswer(List<Long> ids, String recipe, boolean hungarian) {
    List<SlotProposal.Pick> picks = new ArrayList<>();
    String reason = hungarian ? "Jól illik ide." : "A good fit for this slot.";
    if (recipe != null) {
      picks.add(new SlotProposal.Pick(null, reason, recipe));
    }
    for (Long id : ids.subList(0, Math.min(ids.size(), MAX_SLOT_MEALS))) {
      picks.add(new SlotProposal.Pick(id, reason, null));
    }
    return JSON.writeValueAsString(new SlotProposal(picks));
  }
}
