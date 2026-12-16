package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A Drive for the index tests: a map of folder id to children, a call counter and a fail switch.
 */
final class ScriptedDrive implements DriveGateway {

  final Map<String, List<DriveEntry>> childrenByParent = new HashMap<>();
  final AtomicInteger childrenCalls = new AtomicInteger();
  volatile boolean failing;
  volatile long delayMillis;

  ScriptedDrive add(String parent, DriveEntry... entries) {
    childrenByParent.computeIfAbsent(parent, id -> new ArrayList<>()).addAll(List.of(entries));
    return this;
  }

  static DriveEntry file(String id, String name, String parent) {
    return new DriveEntry(id, name, "application/pdf", parent, null, "", "");
  }

  static DriveEntry file(String id, String name, String parent, Instant modified) {
    return new DriveEntry(id, name, "application/pdf", parent, modified, "", "");
  }

  static DriveEntry folder(String id, String name, String parent) {
    return new DriveEntry(id, name, DriveEntry.FOLDER, parent, null, "", "");
  }

  static DriveEntry shortcut(String id, String name, String parent, String target, String mime) {
    return new DriveEntry(id, name, DriveEntry.SHORTCUT, parent, null, target, mime);
  }

  @Override
  public Optional<DriveFolder> folder(String id) {
    return Optional.empty();
  }

  @Override
  public List<DriveEntry> children(Collection<String> parentIds) {
    childrenCalls.incrementAndGet();
    if (delayMillis > 0) {
      try {
        Thread.sleep(delayMillis);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }
    if (failing) {
      throw new RecipesUnavailableException("Drive did not answer", null);
    }
    List<DriveEntry> result = new ArrayList<>();
    for (String parent : parentIds) {
      result.addAll(childrenByParent.getOrDefault(parent, List.of()));
    }
    return result;
  }

  @Override
  public Set<String> textMatches(String text) {
    return Set.of();
  }

  @Override
  public DriveContent content(String id, String mimeType, int maxBytes) {
    return DriveContent.none(DriveContent.Status.MISSING);
  }
}
