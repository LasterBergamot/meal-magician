package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The in-memory list of each household's recipe files, so a search never calls Drive for names
 * (Google matches only the start of a name, so "leves" would miss "Húsleves"; the app matches names
 * itself against this list).
 *
 * <p><b>Tenant isolation.</b> The list is keyed by household and starts at that household's own
 * connected folder: a file is in it only if the walk from that folder found it. Everything else in
 * this module that comes from Google for another reason (a text search covers every folder the app
 * can see) is checked against this list.
 *
 * <p><b>Life of a list.</b> It is kept for {@code index-ttl} (10 minutes) and then loaded again by
 * the next use; an <em>empty</em> list only for {@code empty-index-ttl} (1 minute), because a share
 * that has just been made reaches the files a few minutes later. At most one load runs per
 * household at a time: the others wait and then use its result. If a reload fails and an older list
 * exists, the older list is served marked {@code stale} and the next attempt waits {@link
 * #RETRY_AFTER_FAILURE}. The first load of a household that fails is an exception, because there is
 * nothing to fall back on.
 *
 * <p>The walk is breadth first, level by level, one Drive call per level (the gateway splits long
 * levels). It stops at the limits of {@link RecipesProperties} and sets {@code truncated}. A
 * shortcut to a file is listed under the target's id; a shortcut to a folder is skipped (it could
 * lead out of the household's folder or round in a circle). A folder is walked once, so a folder
 * with two parents cannot loop.
 *
 * <p>Drive calls never run inside a database transaction: nothing here uses the database.
 */
@Component
public class RecipeIndex {

  /** How long a failed reload is not tried again while an older list is served. */
  static final Duration RETRY_AFTER_FAILURE = Duration.ofSeconds(30);

  private static final String PATH_SEPARATOR = " / ";

  private final ObjectProvider<DriveGateway> gateway;
  private final Clock clock;
  private final RecipesProperties properties;
  private final Map<Long, Slot> slots = new ConcurrentHashMap<>();

  /**
   * Creates the index.
   *
   * @param gateway the Drive client; absent while the module is off
   * @param clock the application clock
   * @param properties the module's settings
   */
  public RecipeIndex(
      ObjectProvider<DriveGateway> gateway, Clock clock, RecipesProperties properties) {
    this.gateway = gateway;
    this.clock = clock;
    this.properties = properties;
  }

  /**
   * What {@link #access} returns.
   *
   * @param snapshot the list to use
   * @param rebuilt {@code true} when this very call loaded it from Drive, so the caller can bring
   *     the names stored on meals up to date
   */
  public record Access(Snapshot snapshot, boolean rebuilt) {}

  /**
   * The household's current list, loading it first if it is missing, out of date or for another
   * folder.
   *
   * @param householdId the household
   * @param folderId the household's connected folder
   * @return the list and whether it was just loaded
   * @throws RecipesUnavailableException if it must be loaded and Drive fails, and no older list of
   *     this folder exists
   */
  public Access access(long householdId, String folderId) {
    Slot slot = slots.computeIfAbsent(householdId, id -> new Slot());
    Snapshot current = slot.snapshot;
    if (usable(current, folderId)) {
      return new Access(current, false);
    }
    slot.lock.lock();
    try {
      current = slot.snapshot;
      if (usable(current, folderId)) {
        return new Access(current, false);
      }
      Snapshot older = current != null && current.folderId().equals(folderId) ? current : null;
      try {
        Snapshot built = build(folderId);
        slot.snapshot = built;
        return new Access(built, true);
      } catch (RecipesUnavailableException failure) {
        if (older == null) {
          throw failure;
        }
        Snapshot kept = older.failedReload(clock.instant().plus(RETRY_AFTER_FAILURE));
        slot.snapshot = kept;
        return new Access(kept, false);
      }
    } finally {
      slot.lock.unlock();
    }
  }

  /**
   * Forgets the household's list altogether: the folder was connected, replaced or disconnected.
   *
   * @param householdId the household
   */
  public void drop(long householdId) {
    slots.remove(householdId);
  }

  /**
   * Marks the household's list as out of date so the next use loads it again, but keeps it as a
   * fallback if Drive is down at that moment ("refresh").
   *
   * @param householdId the household
   */
  public void expire(long householdId) {
    Slot slot = slots.get(householdId);
    if (slot != null && slot.snapshot != null) {
      slot.snapshot = slot.snapshot.expired(clock.instant());
    }
  }

  private boolean usable(Snapshot snapshot, String folderId) {
    return snapshot != null
        && snapshot.folderId().equals(folderId)
        && clock.instant().isBefore(snapshot.validUntil());
  }

  private Snapshot build(String rootId) {
    DriveGateway drive = gateway.getIfAvailable();
    if (drive == null) {
      throw new RecipesUnavailableException("No Drive client is configured", null);
    }
    Map<String, String> paths = new HashMap<>();
    paths.put(rootId, "");
    Set<String> seenFolders = new HashSet<>(Set.of(rootId));
    Map<String, IndexedFile> files = new LinkedHashMap<>();
    boolean truncated = false;
    List<String> level = List.of(rootId);
    while (!level.isEmpty()) {
      List<String> next = new ArrayList<>();
      for (DriveEntry entry : drive.children(level)) {
        String parentPath = paths.getOrDefault(entry.parentId(), "");
        if (entry.isFolder()) {
          if (seenFolders.contains(entry.id())) {
            continue;
          }
          if (seenFolders.size() >= properties.maxFolders()) {
            truncated = true;
            continue;
          }
          seenFolders.add(entry.id());
          paths.put(
              entry.id(),
              parentPath.isEmpty() ? entry.name() : parentPath + PATH_SEPARATOR + entry.name());
          next.add(entry.id());
        } else if (!entry.isShortcut()) {
          truncated |=
              add(
                  files,
                  entry.id(),
                  entry.name(),
                  entry.mimeType(),
                  parentPath,
                  entry.modifiedTime());
        } else if (!entry.shortcutTargetId().isEmpty()
            && !DriveEntry.FOLDER.equals(entry.shortcutTargetMimeType())) {
          truncated |=
              add(
                  files,
                  entry.shortcutTargetId(),
                  entry.name(),
                  entry.shortcutTargetMimeType(),
                  parentPath,
                  entry.modifiedTime());
        }
      }
      level = next;
    }
    Instant now = clock.instant();
    Duration keep = files.isEmpty() ? properties.emptyIndexTtl() : properties.indexTtl();
    return new Snapshot(
        rootId, Collections.unmodifiableMap(files), now, now.plus(keep), truncated, false);
  }

  /** Adds a file unless it is already there; returns {@code true} when the limit refused it. */
  private boolean add(
      Map<String, IndexedFile> files,
      String id,
      String name,
      String mimeType,
      String folderPath,
      Instant modifiedTime) {
    if (files.containsKey(id)) {
      return false;
    }
    if (files.size() >= properties.maxFiles()) {
      return true;
    }
    files.put(id, IndexedFile.of(id, name, mimeType, folderPath, modifiedTime));
    return false;
  }

  /** One household's list and the lock that lets only one load run at a time. */
  private static final class Slot {
    private final ReentrantLock lock = new ReentrantLock();
    private volatile Snapshot snapshot;
  }
}
