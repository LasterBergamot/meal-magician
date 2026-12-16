package hu.lasterbergamot.mealmagician.recipes;

import hu.lasterbergamot.mealmagician.catalog.MealService;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import hu.lasterbergamot.mealmagician.household.CurrentHousehold;
import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.OwnerOnlyException;
import hu.lasterbergamot.mealmagician.recipes.internal.ConnectedFolder;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveContent;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveFolder;
import hu.lasterbergamot.mealmagician.recipes.internal.DriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.FolderLinks;
import hu.lasterbergamot.mealmagician.recipes.internal.GoogleDriveGateway;
import hu.lasterbergamot.mealmagician.recipes.internal.IndexedFile;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipeFolderStore;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipeIndex;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipeRanking;
import hu.lasterbergamot.mealmagician.recipes.internal.RecipesProperties;
import hu.lasterbergamot.mealmagician.recipes.internal.Snapshot;
import hu.lasterbergamot.mealmagician.recipes.internal.WordText;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * The public entry point of the recipes module: connect a household's Google Drive recipe folder,
 * list and search its files, and say which files still exist (PLAN.md D34).
 *
 * <p><b>Who may do what.</b> Every method checks the person's membership first (another household
 * gives {@code HouseholdNotFoundException}, 404). Connecting and disconnecting are for the
 * household's owner ({@code OwnerOnlyException}, 403); searching, listing, checking and refreshing
 * are for every member. While the module is off ({@code mm.recipes.enabled=false}) every method
 * except {@link #enabled} throws {@link RecipesDisabledException}.
 *
 * <p><b>Tenant isolation.</b> All households share their folders with the same app account, so
 * nothing from Drive is trusted as household-safe. A household's files are the ones its own folder
 * walk found (the {@code RecipeIndex}); a text match from Google is used only if its id is in that
 * list.
 *
 * <p><b>Drive and the database.</b> Drive calls are slow and can fail, so no method here is
 * transactional and none may be called from inside a transaction. A failing Drive never reads as
 * "nothing found" or "file missing": searches return the name matches they have with a flag, and
 * {@link #check} says {@link FileState#UNKNOWN}. Drive being unreachable is {@link
 * RecipesUnavailableException}, where a method says so.
 *
 * <p>Folder ids, file names, search text and addresses are household data or personal data and are
 * never logged or put in an exception message.
 */
@Service
public class RecipeService {

  /** The longest folder name stored (the {@code recipe_folder.name} column). */
  private static final int FOLDER_NAME_MAX = 300;

  /** The longest search text used; more is cut, so a query cannot grow without bound. */
  private static final int QUERY_MAX = 100;

  /** The largest file content read, in bytes: a long scanned PDF fits, a film does not. */
  static final int CONTENT_MAX = 10 * 1024 * 1024;

  private static final String WORD =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

  /** The types {@link #read} can make something of. */
  private static final Set<String> READABLE =
      Set.of(GoogleDriveGateway.GOOGLE_DOC, WORD, "application/pdf", "image/jpeg", "image/png");

  /** The shortest text sent to Google: one or two letters would match almost every file. */
  private static final int TEXT_SEARCH_MIN = 3;

  private final RecipesProperties properties;
  private final HouseholdService households;
  private final MealService meals;
  private final RecipeFolderStore folders;
  private final RecipeIndex index;
  private final ObjectProvider<DriveGateway> gateway;
  private final Clock clock;

  /**
   * Creates the service.
   *
   * @param properties the {@code mm.recipes.*} settings
   * @param households does the membership and owner checks
   * @param meals the meal library, whose stored file names are refreshed after a list is loaded
   * @param folders the stored connected folders
   * @param index the in-memory file lists
   * @param gateway the Drive client; absent while the module is off
   * @param clock the application clock
   */
  public RecipeService(
      RecipesProperties properties,
      HouseholdService households,
      MealService meals,
      RecipeFolderStore folders,
      RecipeIndex index,
      ObjectProvider<DriveGateway> gateway,
      Clock clock) {
    this.properties = properties;
    this.households = households;
    this.meals = meals;
    this.folders = folders;
    this.index = index;
    this.gateway = gateway;
    this.clock = clock;
  }

  /**
   * Whether the module is switched on ({@code mm.recipes.enabled}). Pages call this to decide
   * whether to show their entry points; it needs no signed-in person and touches no database or
   * network.
   *
   * @return {@code true} when the module is on
   */
  public boolean enabled() {
    return properties.enabled();
  }

  /**
   * The state of the household's recipe folder, for the folder page. It loads the file list if it
   * is not current, so it can take a few seconds when Drive is slow.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @return the status; {@code connected} is {@code false} when no folder is set, {@code available}
   *     is {@code false} when Drive could not be reached for the list
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public FolderStatus status(long userId, long householdId) {
    requireMember(userId, householdId);
    Optional<ConnectedFolder> folder = folders.find(householdId);
    if (folder.isEmpty()) {
      return new FolderStatus(properties.account(), false, null, 0, null, false, true);
    }
    try {
      Snapshot snapshot = snapshot(userId, householdId, folder.get());
      return new FolderStatus(
          properties.account(),
          true,
          folder.get().name(),
          snapshot.files().size(),
          snapshot.checkedAt(),
          snapshot.truncated(),
          !snapshot.stale());
    } catch (RecipesUnavailableException unreachable) {
      return new FolderStatus(
          properties.account(), true, folder.get().name(), 0, null, false, false);
    }
  }

  /**
   * Connects a Drive folder as the household's recipe folder, replacing an earlier one. The checks
   * run in this order, and the first failure wins: the person is the household's owner; the text is
   * a folder link or id; Drive shows the folder to the app; it is a folder; its Drive owner is this
   * person (otherwise anybody who knew a folder's link could list its file names); no other
   * household has it.
   *
   * <p>The file list is not loaded here: the first search or the status loads it, so a folder
   * shared a moment ago (whose files Google does not show for a few minutes) is not cached as empty
   * for long.
   *
   * @param userId the {@code app_user} id of the person connecting
   * @param userEmail that person's verified address, compared with the folder's Drive owner
   *     (trimmed, ignoring case); never logged
   * @param householdId the household
   * @param linkOrId a Drive folder link in any of its forms, or the bare id
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws OwnerOnlyException if the person is a member but not an owner
   * @throws FolderRefusedException with the {@link FolderProblem} when the folder cannot be used
   * @throws RecipesDisabledException if the module is off
   */
  public void connect(long userId, String userEmail, long householdId, String linkOrId) {
    requireOwner(userId, householdId);
    String id =
        FolderLinks.idOf(linkOrId)
            .orElseThrow(() -> new FolderRefusedException(FolderProblem.LINK_INVALID));
    DriveGateway drive = drive();
    DriveFolder folder;
    try {
      folder =
          drive.folder(id).orElseThrow(() -> new FolderRefusedException(FolderProblem.NOT_SHARED));
    } catch (RecipesUnavailableException unreachable) {
      throw new FolderRefusedException(FolderProblem.UNAVAILABLE);
    }
    if (!folder.folder()) {
      throw new FolderRefusedException(FolderProblem.NOT_A_FOLDER);
    }
    if (!drive.isOwnedBy(folder, userEmail)) {
      throw new FolderRefusedException(FolderProblem.NOT_YOURS);
    }
    try {
      folders.connect(
          householdId, id, cut(folder.name(), FOLDER_NAME_MAX), userId, Instant.now(clock));
    } catch (DataIntegrityViolationException alreadyConnected) {
      throw new FolderRefusedException(FolderProblem.TAKEN);
    }
    index.drop(householdId);
  }

  /**
   * Disconnects the household's recipe folder. Meals keep the files they already link to (their
   * stored names), but no new file can be linked until a folder is connected again.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws OwnerOnlyException if the person is a member but not an owner
   * @throws RecipesDisabledException if the module is off
   */
  public void disconnect(long userId, long householdId) {
    requireOwner(userId, householdId);
    folders.disconnect(householdId);
    index.drop(householdId);
  }

  /**
   * Loads the household's file list again now (the "Refresh" button) and returns the new status. If
   * Drive fails, the older list stays in use and the status says it is not available. Any member
   * may refresh.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @return the status after the reload
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public FolderStatus refresh(long userId, long householdId) {
    requireMember(userId, householdId);
    index.expire(householdId);
    return status(userId, householdId);
  }

  /**
   * Searches the household's recipe files.
   *
   * <p>With a text, names are matched after removing accents and ignoring case ("leves" finds
   * "Húsleves.pdf", "tejfol" finds "Tejföl"), ranked starts-with first, then contains, then files
   * whose <em>text</em> holds the words (asked from Google from three characters on, and marked
   * {@code byText}); ties go by name in Hungarian order. With no text, it suggests files that share
   * a word of three or more letters with {@code mealName}, or else the latest changed files.
   *
   * <p>If Drive fails the matches already known are returned and a flag says what failed; an empty
   * result never means "Drive failed".
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param query the typed text; blank for suggestions; cut to 100 characters
   * @param mealName the name of the meal being edited, used only when {@code query} is blank; may
   *     be {@code null}
   * @param limit the most hits to return
   * @return the hits and the flags
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public RecipeSearchResult search(
      long userId, long householdId, String query, String mealName, int limit) {
    requireMember(userId, householdId);
    Optional<ConnectedFolder> folder = folders.find(householdId);
    if (folder.isEmpty()) {
      return new RecipeSearchResult(List.of(), false, false, false);
    }
    Snapshot snapshot;
    try {
      snapshot = snapshot(userId, householdId, folder.get());
    } catch (RecipesUnavailableException unreachable) {
      return new RecipeSearchResult(List.of(), false, true, true);
    }
    String text = cut(query == null ? "" : query.strip(), QUERY_MAX);
    int max = Math.max(limit, 0);
    if (text.isEmpty()) {
      return new RecipeSearchResult(
          RecipeRanking.similarTo(snapshot, mealName, max), false, true, false);
    }
    List<RecipeHit> hits = new ArrayList<>(RecipeRanking.byName(snapshot, text));
    boolean textSearchFailed = false;
    if (!snapshot.isEmpty() && textSearchWanted(text)) {
      try {
        Set<String> listed = new LinkedHashSet<>();
        hits.forEach(hit -> listed.add(hit.file().fileId()));
        hits.addAll(RecipeRanking.byText(snapshot, drive().textMatches(text), listed));
      } catch (RecipesUnavailableException unreachable) {
        textSearchFailed = true;
      }
    }
    List<RecipeHit> limited = hits.stream().limit(max).toList();
    return new RecipeSearchResult(limited, textSearchFailed, true, false);
  }

  /**
   * Every file in the household's recipe folder, grouped by subfolder and then by name, for the
   * overview page.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @return the files; empty when no folder is connected
   * @throws RecipesUnavailableException if the list must be loaded and Drive fails, and no older
   *     list exists
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public List<RecipeHit> list(long userId, long householdId) {
    requireMember(userId, householdId);
    return folders
        .find(householdId)
        .map(folder -> RecipeRanking.all(snapshot(userId, householdId, folder)))
        .orElse(List.of());
  }

  /**
   * Says whether files that meals link to are still in the folder. A file is {@link
   * FileState#UNKNOWN}, never {@link FileState#MISSING}, whenever the answer might be wrong: no
   * folder is connected, Drive could not be reached or the list is an out-of-date fallback, the
   * list is empty (a new share takes minutes to show its files), or the list was cut at its limit.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param fileIds the Drive file ids to check
   * @return one state per distinct id, in the order given
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public Map<String, FileState> check(long userId, long householdId, Collection<String> fileIds) {
    requireMember(userId, householdId);
    Snapshot snapshot =
        folders.find(householdId).map(f -> snapshotOrNull(userId, householdId, f)).orElse(null);
    Map<String, FileState> states = new LinkedHashMap<>();
    for (String id : fileIds) {
      states.put(id, stateOf(snapshot, id));
    }
    return states;
  }

  /**
   * Looks files up in the household's recipe folder; this is what {@code catalog.RecipeFileLookup}
   * answers with, so a meal can only link to files that really are in the folder.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param fileIds the Drive file ids to look for
   * @return the files that are in the folder, by id; empty when no folder is connected
   * @throws RecipesUnavailableException if the list must be loaded and Drive fails, and no older
   *     list exists
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public Map<String, RecipeFile> find(long userId, long householdId, Collection<String> fileIds) {
    requireMember(userId, householdId);
    Optional<ConnectedFolder> folder = folders.find(householdId);
    if (folder.isEmpty()) {
      return Map.of();
    }
    Snapshot snapshot = snapshot(userId, householdId, folder.get());
    Map<String, RecipeFile> found = new LinkedHashMap<>();
    for (String id : fileIds) {
      IndexedFile file = snapshot.files().get(id);
      if (file != null) {
        found.put(id, new RecipeFile(file.id(), file.name(), file.mimeType()));
      }
    }
    return found;
  }

  /**
   * Reads what is in one recipe file (#231), for a person who asked for exactly that file. The file
   * must be in the household's own folder: the app's Drive account can read the folders of every
   * household, so an id alone proves nothing.
   *
   * <p>Nothing is kept: every call reads the file again. It can take seconds, so never call it
   * inside a database transaction.
   *
   * @param userId the {@code app_user} id of the person asking
   * @param householdId the household
   * @param fileId the Drive file id
   * @return the text of a Google Doc or a Word file, the bytes of a PDF or a photo, or the reason
   *     the file was not read
   * @throws hu.lasterbergamot.mealmagician.household.HouseholdNotFoundException if the person is
   *     not a member
   * @throws RecipesDisabledException if the module is off
   */
  public RecipeContent read(long userId, long householdId, String fileId) {
    try {
      RecipeFile file = find(userId, householdId, List.of(fileId)).get(fileId);
      if (file == null) {
        return new RecipeContent.Unreadable(RecipeContent.Reason.MISSING);
      }
      if (!READABLE.contains(file.mimeType())) {
        return new RecipeContent.Unreadable(RecipeContent.Reason.UNSUPPORTED);
      }
      DriveContent content = drive().content(fileId, file.mimeType(), CONTENT_MAX);
      return switch (content.status()) {
        case OK -> contentOf(content.bytes(), file.mimeType());
        case MISSING -> new RecipeContent.Unreadable(RecipeContent.Reason.MISSING);
        case BLOCKED -> new RecipeContent.Unreadable(RecipeContent.Reason.BLOCKED);
        case TOO_LARGE -> new RecipeContent.Unreadable(RecipeContent.Reason.TOO_LARGE);
      };
    } catch (RecipesUnavailableException unreachable) {
      return new RecipeContent.Unreadable(RecipeContent.Reason.UNAVAILABLE);
    }
  }

  private static RecipeContent contentOf(byte[] bytes, String mimeType) {
    Optional<String> text;
    if (GoogleDriveGateway.GOOGLE_DOC.equals(mimeType)) {
      text = Optional.of(new String(bytes, StandardCharsets.UTF_8).replace("\uFEFF", "").strip());
    } else if (WORD.equals(mimeType)) {
      text = WordText.of(bytes);
    } else if (bytes.length > 0) {
      return new RecipeContent.Binary(bytes, mimeType);
    } else {
      text = Optional.empty();
    }
    return text.filter(found -> !found.isEmpty())
        .<RecipeContent>map(RecipeContent.Text::new)
        .orElse(new RecipeContent.Unreadable(RecipeContent.Reason.DAMAGED));
  }

  /** The list, or {@code null} when it cannot be had (Drive down and no older list). */
  private Snapshot snapshotOrNull(long userId, long householdId, ConnectedFolder folder) {
    try {
      return snapshot(userId, householdId, folder);
    } catch (RecipesUnavailableException unreachable) {
      return null;
    }
  }

  private static FileState stateOf(Snapshot snapshot, String id) {
    if (snapshot == null || snapshot.stale() || snapshot.isEmpty()) {
      return FileState.UNKNOWN;
    }
    if (snapshot.files().containsKey(id)) {
      return FileState.OK;
    }
    return snapshot.truncated() ? FileState.UNKNOWN : FileState.MISSING;
  }

  private static boolean textSearchWanted(String text) {
    // Characters, not UTF-16 units: "ő" counts as one however it is encoded.
    return text.codePointCount(0, text.length()) >= TEXT_SEARCH_MIN;
  }

  /**
   * The household's current list; after a load, the names stored on meals are brought up to date.
   */
  private Snapshot snapshot(long userId, long householdId, ConnectedFolder folder) {
    RecipeIndex.Access access = index.access(householdId, folder.folderId());
    if (access.rebuilt()) {
      Map<String, String> names = new LinkedHashMap<>();
      access.snapshot().files().forEach((id, file) -> names.put(id, file.name()));
      meals.refreshRecipeNames(userId, householdId, names);
    }
    return access.snapshot();
  }

  private DriveGateway drive() {
    DriveGateway drive = gateway.getIfAvailable();
    if (drive == null) {
      throw new RecipesUnavailableException("No Drive client is configured", null);
    }
    return drive;
  }

  private CurrentHousehold requireMember(long userId, long householdId) {
    if (!properties.enabled()) {
      throw new RecipesDisabledException();
    }
    return households.require(householdId, userId);
  }

  private void requireOwner(long userId, long householdId) {
    if (!requireMember(userId, householdId).isOwner()) {
      throw new OwnerOnlyException(householdId);
    }
  }

  private static String cut(String text, int max) {
    return text.length() > max ? text.substring(0, max) : text;
  }
}
