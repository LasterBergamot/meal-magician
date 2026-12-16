package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.AcceptResult;
import hu.lasterbergamot.mealmagician.assistant.DraftClosedException;
import hu.lasterbergamot.mealmagician.assistant.DraftItemView;
import hu.lasterbergamot.mealmagician.assistant.DraftNotFoundException;
import hu.lasterbergamot.mealmagician.assistant.DraftStatus;
import hu.lasterbergamot.mealmagician.assistant.DraftView;
import hu.lasterbergamot.mealmagician.assistant.InvalidRequestException;
import hu.lasterbergamot.mealmagician.assistant.SlotSuggestion;
import hu.lasterbergamot.mealmagician.catalog.MealDetails;
import hu.lasterbergamot.mealmagician.catalog.MealSearch;
import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.MealView;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.planning.CopyMode;
import hu.lasterbergamot.mealmagician.planning.DraftSlot;
import hu.lasterbergamot.mealmagician.planning.PlanningService;
import hu.lasterbergamot.mealmagician.planning.SlotType;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The life of a draft: making one with the model, refining it, trimming it, turning an idea into a
 * library meal, and accepting or discarding it. {@code AssistantService} is the public face; this
 * class does the work.
 *
 * <p>Every method first checks that the person belongs to the household, so a draft of another
 * household is a 404 ({@link DraftNotFoundException}) exactly like a draft that does not exist. Any
 * member may use any of the household's drafts.
 *
 * <p><strong>Transactions.</strong> The service has no transaction around the model calls: {@link
 * #draftWeek} and {@link #refine} talk to the model first (it can take many seconds) and then store
 * the result in a short transaction ({@link DraftStore}). Everything that does not call the model
 * is one transaction. {@link #accept} deliberately runs the claim and the plan write together, so a
 * refused write (a week that changed, an archived meal) leaves the draft open. Where a suggested
 * recipe needs a meal (#229), the recipe folder is asked <em>before</em> that transaction starts,
 * because Google Drive may take seconds to answer.
 */
@Service
@ConditionalOnProperty(prefix = "mm.ai", name = "enabled", havingValue = "true")
public class DraftService {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final TypeReference<List<Turn>> TURNS = new TypeReference<>() {};

  private static final Comparator<DraftItemEntity> ORDER =
      Comparator.comparing(DraftItemEntity::getDayDate)
          .thenComparing(item -> item.getSlotType().ordinal())
          .thenComparingInt(DraftItemEntity::getPosition)
          .thenComparing(DraftItemEntity::getId);

  private final DraftStore store;
  private final DraftRepository drafts;
  private final DraftItemRepository items;
  private final DraftGenerator generator;
  private final MealService meals;
  private final PlanningService planning;
  private final HouseholdService households;
  private final RecipeMeals recipeMeals;
  private final TransactionTemplate transaction;

  /**
   * Creates the service.
   *
   * @param store writes a new or refined draft in one short transaction
   * @param drafts persistence for drafts
   * @param items persistence for draft items
   * @param generator asks the model and checks the answer
   * @param meals the catalog's public service
   * @param planning the planner's public service, whose {@code applyDraft} writes the plan
   * @param households does the membership check
   * @param recipeMeals makes the meals of suggested recipe files
   * @param transaction runs the writes that follow a look into the recipe folder
   */
  public DraftService(
      DraftStore store,
      DraftRepository drafts,
      DraftItemRepository items,
      DraftGenerator generator,
      MealService meals,
      PlanningService planning,
      HouseholdService households,
      RecipeMeals recipeMeals,
      TransactionTemplate transaction) {
    this.store = store;
    this.drafts = drafts;
    this.items = items;
    this.generator = generator;
    this.meals = meals;
    this.planning = planning;
    this.households = households;
    this.recipeMeals = recipeMeals;
    this.transaction = transaction;
  }

  /**
   * Makes a draft for the week that contains a day. Drafts older than seven days are purged as part
   * of storing the new one.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param locale the person's language, which the model answers in
   * @param anyDayInWeek any day of the week to plan
   * @param request what the person asked, at most 1 200 characters; {@code null} counts as empty
   * @return the stored draft
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws InvalidRequestException if the request is longer than 1 200 characters; no model call
   *     was made
   * @throws hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException if the household's
   *     monthly allowance is used up; no model call was made
   * @throws hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException if the model failed
   * @throws hu.lasterbergamot.mealmagician.assistant.DraftGenerationException if the model's answer
   *     was unusable twice
   */
  public DraftView draftWeek(
      long userId, long householdId, Locale locale, LocalDate anyDayInWeek, String request) {
    households.require(householdId, userId);
    String text = Objects.requireNonNullElse(request, "");
    checkLength(text);
    LocalDate monday = anyDayInWeek.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    DraftGenerator.Generated made =
        generator.generate(userId, householdId, locale, monday, List.of(), text, null);
    String conversation = toJson(List.of(Turn.user(text), Turn.assistant(made.reply())));
    DraftEntity saved =
        store.create(
            householdId,
            userId,
            monday,
            text,
            conversation,
            made.result().summary(),
            made.result().items());
    return view(userId, saved);
  }

  /**
   * Suggests up to three library meals or recipes for one slot. Nothing is stored: the suggestions
   * are only shown, and planning one goes through the planner's normal "add to slot" route.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param locale the person's language, which the reasons are written in
   * @param date the day of the slot
   * @param slotType the slot type
   * @return at most three suggestions, best first; empty when nothing fits
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException if the household's
   *     monthly allowance is used up; no model call was made
   * @throws hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException if the model failed
   * @throws hu.lasterbergamot.mealmagician.assistant.DraftGenerationException if the model's answer
   *     was not JSON twice
   */
  public List<SlotSuggestion> suggestSlot(
      long userId, long householdId, Locale locale, LocalDate date, SlotType slotType) {
    households.require(householdId, userId);
    return generator.suggestSlot(userId, householdId, locale, date, slotType);
  }

  /**
   * Makes the meal of a suggested recipe and puts it into a slot in one step (#229).
   *
   * @param userId the {@code app_user} id of the person who chose it
   * @param householdId the household
   * @param date the day of the slot
   * @param slotType the slot type
   * @param fileId the recipe file
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException if the recipe cannot
   *     be used; nothing was written
   */
  public void planRecipe(
      long userId, long householdId, LocalDate date, SlotType slotType, String fileId) {
    households.require(householdId, userId);
    recipeMeals.plan(userId, householdId, date, slotType, fileId);
  }

  /**
   * Changes an open draft after a follow-up ("less meat on Tuesday"). The draft's items are
   * replaced by the model's new proposal, which sees the draft as it stands now, including what
   * members removed by hand.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param locale the person's language
   * @param draftId the draft
   * @param message the follow-up, at most 1 200 characters; {@code null} counts as empty
   * @return the draft after the change
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws DraftNotFoundException if the draft is not in this household
   * @throws DraftClosedException if the draft was accepted
   * @throws InvalidRequestException if the message is longer than 1 200 characters; no model call
   *     was made
   * @throws hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException if the household's
   *     monthly allowance is used up; no model call was made
   * @throws hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException if the model failed
   * @throws hu.lasterbergamot.mealmagician.assistant.DraftGenerationException if the model's answer
   *     was unusable twice
   */
  public DraftView refine(
      long userId, long householdId, Locale locale, long draftId, String message) {
    households.require(householdId, userId);
    String text = Objects.requireNonNullElse(message, "");
    checkLength(text);
    DraftEntity draft = findOpen(householdId, draftId);
    DraftView current = view(userId, draft);
    List<Turn> history = fromJson(draft.getConversation());
    DraftGenerator.Generated made =
        generator.generate(
            userId, householdId, locale, draft.getWeekStart(), history, text, current);
    List<Turn> turns = new ArrayList<>(history);
    turns.add(Turn.user(text));
    turns.add(Turn.assistant(made.reply()));
    DraftEntity saved =
        store.replace(
            householdId, draftId, toJson(turns), made.result().summary(), made.result().items());
    return view(userId, saved);
  }

  /**
   * Takes one item out of an open draft.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param draftId the draft
   * @param itemId the item
   * @return the draft after the change
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws DraftNotFoundException if the draft or the item is not in this household
   * @throws DraftClosedException if the draft was accepted
   */
  @Transactional
  public DraftView removeItem(long userId, long householdId, long draftId, long itemId) {
    households.require(householdId, userId);
    DraftEntity draft = findOpen(householdId, draftId);
    if (items.deleteOne(itemId, draftId, householdId) == 0) {
      throw new DraftNotFoundException(draftId, itemId);
    }
    return view(userId, draft);
  }

  /**
   * Creates a library meal from an idea (its name, tags and ingredients) and turns the item into a
   * library item. Only now can the item be planned. Both steps happen in one transaction, so a
   * refused meal leaves the idea as it was. An idea from a recipe file becomes a meal with that
   * file linked and nothing guessed, or the meal that uses the file by now.
   *
   * @param userId the {@code app_user} id of the person adding it
   * @param householdId the household
   * @param draftId the draft
   * @param itemId the idea item
   * @return the draft after the change
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws DraftNotFoundException if the draft is not in this household, or the item is not in it
   *     or is not an unresolved idea (already added, for example)
   * @throws DraftClosedException if the draft was accepted
   * @throws hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException if the recipe file
   *     cannot be used; nothing was written
   */
  public DraftView addIdeaToLibrary(long userId, long householdId, long draftId, long itemId) {
    households.require(householdId, userId);
    Map<String, RecipeFile> files =
        recipeFiles(userId, householdId, draftId, item -> item.getId() == itemId);
    return transaction.execute(
        status -> addIdeaToLibrary(userId, householdId, draftId, itemId, files));
  }

  private DraftView addIdeaToLibrary(
      long userId, long householdId, long draftId, long itemId, Map<String, RecipeFile> files) {
    DraftEntity draft = findOpen(householdId, draftId);
    DraftItemEntity idea =
        items
            .findByIdAndDraftIdAndHouseholdId(itemId, draftId, householdId)
            .filter(item -> item.getMealId() == null)
            .orElseThrow(() -> new DraftNotFoundException(draftId, itemId));
    idea.resolveTo(mealOf(userId, householdId, idea, files));
    items.saveAndFlush(idea);
    return view(userId, draft);
  }

  private long mealOf(
      long userId, long householdId, DraftItemEntity idea, Map<String, RecipeFile> files) {
    if (idea.getIdeaRecipeFileId() != null) {
      return recipeMeals.mealFor(
          userId, householdId, idea.getIdeaRecipeFileId(), files, idea.getIdeaName());
    }
    return meals
        .create(
            userId,
            householdId,
            new MealDetails(
                idea.getIdeaName(),
                null,
                DraftValidator.split(idea.getIdeaTags()),
                null,
                DraftValidator.split(idea.getIdeaIngredients())))
        .id();
  }

  /** Asks the recipe folder for the files the chosen items need, outside any transaction. */
  private Map<String, RecipeFile> recipeFiles(
      long userId, long householdId, long draftId, Predicate<DraftItemEntity> chosen) {
    return recipeMeals.lookUp(
        userId,
        householdId,
        items.findByDraftIdAndHouseholdId(draftId, householdId).stream()
            .filter(chosen)
            .map(DraftItemEntity::getIdeaRecipeFileId)
            .filter(Objects::nonNull)
            .toList());
  }

  /**
   * Writes the draft's library meals into the plan and closes the draft. Every suggested recipe
   * file still in the draft becomes a library meal with the file linked and is planned too (#229);
   * the page tells the member how many before they accept. Other ideas that were not added to the
   * library are left out and counted: a made-up idea never reaches the plan by itself.
   *
   * <p>The draft is claimed first with a single conditional update, so of two accepts at the same
   * moment only one writes anything; the other gets {@link DraftClosedException}. The claim and the
   * plan write share one transaction, with the new meals in it: if the plan refuses (the week
   * changed during a replace, a meal was archived since), the claim is rolled back and the draft
   * stays open.
   *
   * @param userId the {@code app_user} id of the person accepting
   * @param householdId the household
   * @param draftId the draft
   * @param mode merge into the week or replace it (D26)
   * @return how many slots were written and how many ideas were left out
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws DraftNotFoundException if the draft is not in this household
   * @throws DraftClosedException if the draft was already accepted
   * @throws hu.lasterbergamot.mealmagician.planning.InvalidPlanException if the draft has no
   *     library meal to write, or a meal was archived since
   * @throws hu.lasterbergamot.mealmagician.planning.PlanConflictException if a replace lost a race
   * @throws hu.lasterbergamot.mealmagician.assistant.RecipeSuggestionException if one of the recipe
   *     files cannot be used; nothing was written and the draft stays open
   */
  public AcceptResult accept(long userId, long householdId, long draftId, CopyMode mode) {
    households.require(householdId, userId);
    Map<String, RecipeFile> files = recipeFiles(userId, householdId, draftId, item -> true);
    return transaction.execute(status -> accept(userId, householdId, draftId, mode, files));
  }

  private AcceptResult accept(
      long userId, long householdId, long draftId, CopyMode mode, Map<String, RecipeFile> files) {
    DraftEntity draft = find(householdId, draftId);
    if (drafts.claim(draftId, householdId) == 0) {
      throw new DraftClosedException(draftId);
    }
    List<DraftItemEntity> all =
        items.findByDraftIdAndHouseholdId(draftId, householdId).stream().sorted(ORDER).toList();
    for (DraftItemEntity item : all) {
      if (item.getIdeaRecipeFileId() != null) {
        item.resolveTo(mealOf(userId, householdId, item, files));
      }
    }
    items.saveAllAndFlush(all);
    List<DraftSlot> slots =
        all.stream()
            .filter(item -> item.getMealId() != null)
            .map(item -> new DraftSlot(item.getDayDate(), item.getSlotType(), item.getMealId()))
            .toList();
    int written = planning.applyDraft(userId, householdId, draft.getWeekStart(), slots, mode);
    return new AcceptResult(written, all.size() - slots.size());
  }

  /**
   * Deletes a draft. An accepted draft can be discarded too: its plan entries are not touched.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param draftId the draft
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws DraftNotFoundException if the draft is not in this household
   */
  @Transactional
  public void discard(long userId, long householdId, long draftId) {
    households.require(householdId, userId);
    if (drafts.deleteOne(draftId, householdId) == 0) {
      throw new DraftNotFoundException(draftId);
    }
  }

  /**
   * Reads a draft.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param draftId the draft
   * @return the draft with its items
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws DraftNotFoundException if the draft is not in this household
   */
  @Transactional(readOnly = true)
  public DraftView draft(long userId, long householdId, long draftId) {
    households.require(householdId, userId);
    return view(userId, find(householdId, draftId));
  }

  private static void checkLength(String text) {
    if (text.length() > InvalidRequestException.MAX_LENGTH) {
      throw new InvalidRequestException(text.length());
    }
  }

  private DraftEntity find(long householdId, long draftId) {
    return drafts
        .findByIdAndHouseholdId(draftId, householdId)
        .orElseThrow(() -> new DraftNotFoundException(draftId));
  }

  private DraftEntity findOpen(long householdId, long draftId) {
    DraftEntity draft = find(householdId, draftId);
    if (draft.getStatus() != DraftStatus.OPEN) {
      throw new DraftClosedException(draftId);
    }
    return draft;
  }

  private DraftView view(long userId, DraftEntity draft) {
    Map<Long, String> names =
        meals.search(userId, draft.getHouseholdId(), new MealSearch("", null, null, true)).stream()
            .collect(Collectors.toMap(MealView::id, MealView::name));
    List<DraftItemView> views =
        items.findByDraftIdAndHouseholdId(draft.getId(), draft.getHouseholdId()).stream()
            .sorted(ORDER)
            .map(item ->
                new DraftItemView(
                    item.getId(),
                    item.getDayDate(),
                    item.getSlotType(),
                    item.getPosition(),
                    item.getMealId(),
                    item.getMealId() == null ? null : names.get(item.getMealId()),
                    item.getIdeaName(),
                    item.getIdeaReason(),
                    DraftValidator.split(item.getIdeaTags()),
                    DraftValidator.split(item.getIdeaIngredients()),
                    item.getIdeaRecipeFileId()))
            .toList();
    return new DraftView(
        draft.getId(),
        draft.getWeekStart(),
        draft.getStatus(),
        draft.getRequestText(),
        draft.getSummary(),
        views,
        draft.getCreatedAt());
  }

  private static String toJson(List<Turn> turns) {
    return JSON.writeValueAsString(turns);
  }

  private static List<Turn> fromJson(String json) {
    return JSON.readValue(json, TURNS);
  }
}
