package hu.lasterbergamot.mealmagician.recipes.internal;

import static hu.lasterbergamot.mealmagician.recipes.internal.ScriptedDrive.file;
import static hu.lasterbergamot.mealmagician.recipes.internal.ScriptedDrive.folder;
import static hu.lasterbergamot.mealmagician.recipes.internal.ScriptedDrive.shortcut;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class RecipeIndexTest {

  private static final String ROOT = "root-folder-1";
  private static final long HOME = 7L;

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-15T10:00:00Z"));
  private final ScriptedDrive drive = new ScriptedDrive();

  private RecipeIndex index;

  @SuppressWarnings("unchecked")
  private static ObjectProvider<DriveGateway> provider(DriveGateway gateway) {
    ObjectProvider<DriveGateway> provider = org.mockito.Mockito.mock(ObjectProvider.class);
    org.mockito.Mockito.when(provider.getIfAvailable()).thenReturn(gateway);
    return provider;
  }

  private static RecipesProperties properties(int maxFiles, int maxFolders) {
    return new RecipesProperties(
        true,
        "x",
        Duration.ofSeconds(5),
        Duration.ofSeconds(20),
        Duration.ofMinutes(10),
        Duration.ofMinutes(1),
        maxFiles,
        maxFolders);
  }

  private RecipeIndex indexWith(int maxFiles, int maxFolders) {
    return new RecipeIndex(provider(drive), clock, properties(maxFiles, maxFolders));
  }

  @BeforeEach
  void setUp() {
    index = indexWith(2000, 200);
  }

  @Test
  void walksLevelByLevelAndRecordsTheFolderPaths() {
    drive
        .add(ROOT, file("file-id-0001", "Top.pdf", ROOT), folder("folder-a-01", "A", ROOT))
        .add(
            "folder-a-01",
            file("file-id-0002", "InA.pdf", "folder-a-01"),
            folder("folder-b-01", "B", "folder-a-01"))
        .add("folder-b-01", file("file-id-0003", "InB.pdf", "folder-b-01"));

    var access = index.access(HOME, ROOT);

    assertThat(access.rebuilt()).isTrue();
    var files = access.snapshot().files();
    assertThat(files.keySet()).containsExactly("file-id-0001", "file-id-0002", "file-id-0003");
    assertThat(files.get("file-id-0001").folderPath()).isEmpty();
    assertThat(files.get("file-id-0002").folderPath()).isEqualTo("A");
    assertThat(files.get("file-id-0003").folderPath()).isEqualTo("A / B");
    assertThat(access.snapshot().truncated()).isFalse();
    assertThat(access.snapshot().stale()).isFalse();
    assertThat(access.snapshot().checkedAt()).isEqualTo(clock.instant());
    assertThat(drive.childrenCalls).hasValue(3);
  }

  @Test
  void aShortcutToAFileIsListedUnderItsTargetAndOtherShortcutsAreSkipped() {
    drive.add(
        ROOT,
        shortcut("short-id-001", "Link to soup", ROOT, "target-id-01", "application/pdf"),
        shortcut("short-id-002", "Link to a folder", ROOT, "folder-id-99", DriveEntry.FOLDER),
        shortcut("short-id-003", "Broken link", ROOT, "", ""),
        file("target-id-01", "Real name.pdf", ROOT));

    var files = index.access(HOME, ROOT).snapshot().files();

    assertThat(files.keySet()).containsExactly("target-id-01");
    assertThat(files.get("target-id-01").name()).isEqualTo("Link to soup");
  }

  @Test
  void aLoopThroughFoldersEndsAndAFileInTwoFoldersIsListedOnce() {
    drive
        .add(
            ROOT,
            folder("folder-a-01", "A", ROOT),
            folder("folder-b-01", "B", ROOT),
            file("file-id-0001", "One.pdf", ROOT))
        .add(
            "folder-a-01",
            folder("folder-b-01", "B", "folder-a-01"),
            file("file-id-0001", "One.pdf", "folder-a-01"))
        .add(
            "folder-b-01",
            folder("folder-a-01", "A", "folder-b-01"),
            folder(ROOT, "Root again", "folder-b-01"));

    var snapshot = index.access(HOME, ROOT).snapshot();

    assertThat(snapshot.files()).hasSize(1);
    assertThat(snapshot.truncated()).isFalse();
    assertThat(drive.childrenCalls).hasValue(2);
  }

  @Test
  void tooManyFoldersTruncateTheList() {
    drive
        .add(ROOT, folder("folder-a-01", "A", ROOT), folder("folder-b-01", "B", ROOT))
        .add("folder-a-01", file("file-id-0001", "InA.pdf", "folder-a-01"))
        .add("folder-b-01", file("file-id-0002", "InB.pdf", "folder-b-01"));
    index = indexWith(2000, 2);

    var snapshot = index.access(HOME, ROOT).snapshot();

    assertThat(snapshot.truncated()).isTrue();
    assertThat(snapshot.files().keySet()).containsExactly("file-id-0001");
  }

  @Test
  void tooManyFilesTruncateTheList() {
    drive.add(
        ROOT,
        file("file-id-0001", "A.pdf", ROOT),
        file("file-id-0002", "B.pdf", ROOT),
        file("file-id-0003", "C.pdf", ROOT));
    index = indexWith(2, 200);

    var snapshot = index.access(HOME, ROOT).snapshot();

    assertThat(snapshot.truncated()).isTrue();
    assertThat(snapshot.files()).hasSize(2);
  }

  @Test
  void aSecondUseWithinTheTimeToLiveAsksDriveNothing() {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    index.access(HOME, ROOT);
    clock.advance(Duration.ofMinutes(9));

    var second = index.access(HOME, ROOT);

    assertThat(second.rebuilt()).isFalse();
    assertThat(drive.childrenCalls).hasValue(1);
  }

  @Test
  void afterTheTimeToLiveTheNextUseLoadsAgain() {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    index.access(HOME, ROOT);
    clock.advance(Duration.ofMinutes(10));

    var second = index.access(HOME, ROOT);

    assertThat(second.rebuilt()).isTrue();
    assertThat(drive.childrenCalls).hasValue(2);
  }

  @Test
  void anEmptyListIsKeptOnlyAMinute() {
    index.access(HOME, ROOT);
    clock.advance(Duration.ofSeconds(59));
    assertThat(index.access(HOME, ROOT).rebuilt()).isFalse();
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));

    clock.advance(Duration.ofSeconds(2));
    var later = index.access(HOME, ROOT);

    assertThat(later.rebuilt()).isTrue();
    assertThat(later.snapshot().files()).hasSize(1);
    assertThat(later.snapshot().isEmpty()).isFalse();
  }

  @Test
  void refreshingLoadsAgainAndDroppingForgetsTheList() {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    index.access(HOME, ROOT);

    index.expire(HOME);
    assertThat(index.access(HOME, ROOT).rebuilt()).isTrue();
    index.drop(HOME);
    assertThat(index.access(HOME, ROOT).rebuilt()).isTrue();

    assertThat(drive.childrenCalls).hasValue(3);
  }

  @Test
  void expiringAnUnknownHouseholdOrAnEmptySlotDoesNothing() {
    index.expire(999L);
    drive.failing = true;
    assertThatThrownBy(() -> index.access(HOME, ROOT))
        .isInstanceOf(RecipesUnavailableException.class);

    index.expire(HOME);

    assertThatThrownBy(() -> index.access(HOME, ROOT))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void aFailedFirstLoadIsAnException() {
    drive.failing = true;

    assertThatThrownBy(() -> index.access(HOME, ROOT))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void aFailedReloadServesTheOlderListMarkedStaleAndWaitsBeforeTryingAgain() {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    Instant first = index.access(HOME, ROOT).snapshot().checkedAt();
    clock.advance(Duration.ofMinutes(11));
    drive.failing = true;

    var failed = index.access(HOME, ROOT);

    assertThat(failed.rebuilt()).isFalse();
    assertThat(failed.snapshot().stale()).isTrue();
    assertThat(failed.snapshot().files()).hasSize(1);
    assertThat(failed.snapshot().checkedAt()).isEqualTo(first);
    int calls = drive.childrenCalls.get();

    clock.advance(Duration.ofSeconds(29));
    assertThat(index.access(HOME, ROOT).snapshot().stale()).isTrue();
    assertThat(drive.childrenCalls).hasValue(calls);

    clock.advance(Duration.ofSeconds(2));
    drive.failing = false;
    var recovered = index.access(HOME, ROOT);
    assertThat(recovered.rebuilt()).isTrue();
    assertThat(recovered.snapshot().stale()).isFalse();
  }

  @Test
  void aListOfAnotherFolderIsNeverUsed() {
    drive
        .add(ROOT, file("file-id-0001", "A.pdf", ROOT))
        .add("other-folder-1", file("file-id-0002", "B.pdf", "other-folder-1"));
    index.access(HOME, ROOT);

    var other = index.access(HOME, "other-folder-1");

    assertThat(other.rebuilt()).isTrue();
    assertThat(other.snapshot().files().keySet()).containsExactly("file-id-0002");
  }

  @Test
  void aFailedLoadOfAnotherFolderDoesNotFallBackToTheOldFoldersList() {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    index.access(HOME, ROOT);
    drive.failing = true;

    assertThatThrownBy(() -> index.access(HOME, "other-folder-1"))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void householdsHaveTheirOwnLists() {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    index.access(HOME, ROOT);

    assertThat(index.access(HOME + 1, ROOT).rebuilt()).isTrue();
  }

  @Test
  void withoutADriveClientThereIsNothingToLoad() {
    var none = new RecipeIndex(provider(null), clock, properties(10, 10));

    assertThatThrownBy(() -> none.access(HOME, ROOT))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void onlyOneLoadRunsAtATimeForAHousehold() throws Exception {
    drive.add(ROOT, file("file-id-0001", "A.pdf", ROOT));
    drive.delayMillis = 200;
    try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
      List<Future<Boolean>> results = new ArrayList<>();
      for (int i = 0; i < 4; i++) {
        results.add(pool.submit(() -> index.access(HOME, ROOT).rebuilt()));
      }
      int builders = 0;
      for (Future<Boolean> result : results) {
        builders += result.get() ? 1 : 0;
      }
      assertThat(builders).isEqualTo(1);
    }
    assertThat(drive.childrenCalls).hasValue(1);
  }
}
