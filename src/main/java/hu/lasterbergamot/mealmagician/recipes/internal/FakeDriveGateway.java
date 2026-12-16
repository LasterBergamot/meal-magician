package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * A made-up Drive for tests, browser tests and {@code task serve}, active with the {@code
 * fake-drive} profile ({@code application-fake-drive.yml} also switches the module on). Everything
 * else (the index, the search, the stored folder, the controllers) runs for real. {@code
 * ProductionConfigGuard} refuses to start under {@code prod} with this profile.
 *
 * <p>The folders:
 *
 * <ul>
 *   <li>{@value #ALPHA} and {@value #BRAVO} belong to <em>whoever connects them</em> ({@link
 *       #isOwnedBy}), and hold different files, so two households can show that they do not see
 *       each other's files;
 *   <li>{@value #NOT_YOURS} is owned by somebody else;
 *   <li>{@value #DOWN} makes every call throw, as if Drive were unreachable;
 *   <li>any other id is "not found", which is what Drive says about a folder that is not shared
 *       ({@value #NOT_SHARED} is one);
 *   <li>the id of a <em>file</em> answers as an item that is not a folder.
 * </ul>
 *
 * <p>Like Google, {@link #textMatches} searches <em>every</em> fake file, in both folders, so the
 * household filter in the index is exercised. Every id is at least 10 characters long, like a real
 * one ({@code RecipeFile.isValidId}).
 */
@Component
@Profile("fake-drive")
public class FakeDriveGateway implements DriveGateway {

  /** A folder that belongs to whoever connects it. */
  public static final String ALPHA = "fakefolder-alpha";

  /** A second folder, with other files, that also belongs to whoever connects it. */
  public static final String BRAVO = "fakefolder-bravo";

  /** A subfolder of {@link #ALPHA}. */
  public static final String SWEETS = "fakefolder-sutemenyek";

  /** A folder that is not shared with the app: Drive answers "not found". */
  public static final String NOT_SHARED = "fakefolder-notshared";

  /** A folder owned by another person. */
  public static final String NOT_YOURS = "fakefolder-notyours";

  /** A folder whose every call fails, as if Drive were down. */
  public static final String DOWN = "fakefolder-down";

  /** The owner of {@link #NOT_YOURS}; an address that cannot exist. */
  static final String SOMEONE_ELSE = "someone.else@fake.invalid";

  /** The marker owner of the demo folders; {@link #isOwnedBy} accepts every person for it. */
  static final String WHOEVER_CONNECTS = "whoever.connects@fake.invalid";

  private static final String PDF = "application/pdf";
  private static final String DOC = "application/vnd.google-apps.document";
  private static final String WORD =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  private static final String JPEG = "image/jpeg";

  /** A small but real Word file: "Rakott krumpli" and, on the next line, its ingredients. */
  private static final String WORD_FILE =
      "UEsDBBQAAAAIAAAAIVxSDyxlXQAAAIUAAAARAAAAd29yZC9kb2N1bWVudC54bWyzKbdKyU8uzU3N"
          + "K1GoyM3JK7Yqt1UqLcqzKleysym3KgARJXZBidn5JSUK2UWluQU5mTb6IDEQWYCkBiqpo1CSn3V4"
          + "YbGOQnZ+ThKQUQUUSc1KO7wtB0WfPsJiOwBQSwECFAMUAAAACAAAACFcUg8sZV0AAACFAAAAEQAA"
          + "AAAAAAAAAAAAgAEAAAAAd29yZC9kb2N1bWVudC54bWxQSwUGAAAAAAEAAQA/AAAAjAAAAAAA";

  private final Map<String, Item> items = new LinkedHashMap<>();

  /** Creates the fake with its fixed folders and files. */
  public FakeDriveGateway() {
    folder(ALPHA, "Alpha recipes", WHOEVER_CONNECTS);
    folder(BRAVO, "Bravo recipes", WHOEVER_CONNECTS);
    folder(NOT_YOURS, "Somebody else's recipes", SOMEONE_ELSE);
    folder(DOWN, "Unreachable recipes", WHOEVER_CONNECTS);
    items.put(
        SWEETS,
        new Item(SWEETS, "Sütemények", DriveEntry.FOLDER, ALPHA, "2026-03-01T08:00:00Z", "", ""));
    file("fakefile-husleves", "Húsleves.pdf", PDF, ALPHA, "2026-04-02T10:00:00Z", "");
    file("fakefile-gulyasleves", "Gulyásleves", DOC, ALPHA, "2026-04-05T10:00:00Z", "");
    file(
        "fakefile-rakottkrumpli",
        "Rakott krumpli.docx",
        WORD,
        ALPHA,
        "2026-04-09T10:00:00Z",
        "krumpli tojás kolbász tejföl");
    file("fakefile-lecso", "Lecsó", DOC, ALPHA, "2026-04-12T10:00:00Z", "");
    file("fakefile-nagyisutije", "nagyi_sutije.jpg", JPEG, SWEETS, "2026-02-14T10:00:00Z", "");
    file(
        "fakefile-tejfolos",
        "Tejfölös csirke.pdf",
        PDF,
        BRAVO,
        "2026-04-20T10:00:00Z",
        "csirke paprika tejföl");
    file("fakefile-lasagne", "Lasagne.pdf", PDF, BRAVO, "2026-04-22T10:00:00Z", "tészta");
  }

  @Override
  public Optional<DriveFolder> folder(String id) {
    check(id);
    return Optional.ofNullable(items.get(id))
        .map(item ->
            new DriveFolder(
                item.id(), item.name(), item.owner(), DriveEntry.FOLDER.equals(item.mime())));
  }

  @Override
  public List<DriveEntry> children(Collection<String> parentIds) {
    parentIds.forEach(FakeDriveGateway::check);
    return items.values().stream()
        .filter(item -> parentIds.contains(item.parent()))
        .map(item ->
            new DriveEntry(
                item.id(),
                item.name(),
                item.mime(),
                item.parent(),
                Instant.parse(item.modified()),
                "",
                ""))
        .toList();
  }

  @Override
  public Set<String> textMatches(String text) {
    String wanted = Texts.fold(text);
    Set<String> found = new LinkedHashSet<>();
    for (Item item : items.values()) {
      if (!DriveEntry.FOLDER.equals(item.mime())
          && Texts.fold(item.name() + " " + item.text()).contains(wanted)) {
        found.add(item.id());
      }
    }
    return found;
  }

  /**
   * The made-up content of a file: its name and search text as a Google Doc's export, and one fixed
   * Word file for every Word type. A PDF or a photo is the same text as bytes, which no reader
   * could open; that is enough, because the scripted model does not look at them.
   */
  @Override
  public DriveContent content(String id, String mimeType, int maxBytes) {
    Item item = items.get(id);
    if (item == null) {
      return DriveContent.none(DriveContent.Status.MISSING);
    }
    return DriveContent.of(
        WORD.equals(mimeType)
            ? Base64.getDecoder().decode(WORD_FILE)
            : (item.name() + "\n" + item.text()).getBytes(StandardCharsets.UTF_8));
  }

  @Override
  public boolean isOwnedBy(DriveFolder folder, String email) {
    return WHOEVER_CONNECTS.equals(folder.ownerEmail()) || folder.ownedBy(email);
  }

  private static void check(String id) {
    if (DOWN.equals(id)) {
      throw new RecipesUnavailableException("The fake Drive is down", null);
    }
  }

  private void folder(String id, String name, String owner) {
    items.put(id, new Item(id, name, DriveEntry.FOLDER, "", "2026-03-01T08:00:00Z", owner, ""));
  }

  private void file(
      String id, String name, String mime, String parent, String modified, String text) {
    items.put(id, new Item(id, name, mime, parent, modified, "", text));
  }

  /** One made-up item: a folder or a file with the text a text search would find. */
  private record Item(
      String id,
      String name,
      String mime,
      String parent,
      String modified,
      String owner,
      String text) {}
}
