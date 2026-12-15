package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.recipes.RecipeHit;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RecipeRankingTest {

  private static Snapshot snapshot(IndexedFile... files) {
    Map<String, IndexedFile> byId = new LinkedHashMap<>();
    for (IndexedFile file : files) {
      byId.put(file.id(), file);
    }
    Instant now = Instant.parse("2026-12-15T10:00:00Z");
    return new Snapshot("root-folder-1", byId, now, now.plusSeconds(600), false, false);
  }

  private static IndexedFile file(String id, String name, String path, String modified) {
    return IndexedFile.of(
        id, name, "application/pdf", path, modified == null ? null : Instant.parse(modified));
  }

  private static List<String> names(List<RecipeHit> hits) {
    return hits.stream().map(hit -> hit.file().name()).toList();
  }

  @Test
  void aNameStartingWithTheQueryComesBeforeOneContainingItThenByHungarianOrder() {
    var snapshot =
        snapshot(
            file("file-id-0001", "Zöld leves", "", null),
            file("file-id-0002", "Húsleves.pdf", "", null),
            file("file-id-0003", "Leves gyorsan", "", null),
            file("file-id-0004", "Ősi leves", "", null),
            file("file-id-0005", "Pörkölt", "", null),
            file("file-id-0006", "Árva leves", "", null));

    assertThat(names(RecipeRanking.byName(snapshot, "  LEVES ")))
        .containsExactly("Leves gyorsan", "Árva leves", "Húsleves.pdf", "Ősi leves", "Zöld leves");
  }

  @Test
  void anAccentFreeQueryFindsAnAccentedName() {
    var snapshot = snapshot(file("file-id-0001", "Tejfölös csirke.pdf", "", null));

    assertThat(names(RecipeRanking.byName(snapshot, "tejfol")))
        .containsExactly("Tejfölös csirke.pdf");
    assertThat(RecipeRanking.byName(snapshot, "tejfol").get(0).byText()).isFalse();
  }

  @Test
  void textMatchesDropIdsOutsideTheListAndNamesAlreadyListed() {
    var snapshot =
        snapshot(
            file("file-id-0001", "Zebra", "Sub", null),
            file("file-id-0002", "Alma", "", null),
            file("file-id-0003", "Listed", "", null));

    var hits =
        RecipeRanking.byText(
            snapshot,
            List.of("file-id-0001", "file-id-0002", "file-id-0003", "another-household-file"),
            Set.of("file-id-0003"));

    assertThat(names(hits)).containsExactly("Alma", "Zebra");
    assertThat(hits).allMatch(RecipeHit::byText);
    assertThat(hits.get(1).folderPath()).isEqualTo("Sub");
  }

  @Test
  void suggestionsRankByTheNumberOfSharedWordsAndMatchInsideWords() {
    var snapshot =
        snapshot(
            file("file-id-0001", "Húsleves.pdf", "", null),
            file("file-id-0002", "Tyúk húsleves tésztával", "", null),
            file("file-id-0003", "Lecsó", "", null));

    var hits = RecipeRanking.similarTo(snapshot, "Leves, tésztával!", 10);

    assertThat(names(hits)).containsExactly("Tyúk húsleves tésztával", "Húsleves.pdf");
  }

  @Test
  void filesSharingTheSameNumberOfWordsGoByName() {
    var snapshot =
        snapshot(
            file("file-id-0001", "Zöld leves", "", null),
            file("file-id-0002", "Árva leves", "", null));

    assertThat(names(RecipeRanking.similarTo(snapshot, "leves", 10)))
        .containsExactly("Árva leves", "Zöld leves");
  }

  @Test
  void aMealWordInsideAFileWordOrTheOtherWayRoundBothCount() {
    var snapshot =
        snapshot(file("file-id-0001", "Leves", "", null), file("file-id-0002", "Lecsó", "", null));

    assertThat(names(RecipeRanking.similarTo(snapshot, "Húsleves", 10))).containsExactly("Leves");
  }

  @Test
  void withNothingSharedTheLatestChangedFilesComeFirstAndUnknownDatesLast() {
    var snapshot =
        snapshot(
            file("file-id-0001", "Old", "", "2026-01-01T00:00:00Z"),
            file("file-id-0002", "Undated", "", null),
            file("file-id-0003", "New", "", "2026-06-01T00:00:00Z"),
            file("file-id-0004", "Also new", "", "2026-06-01T00:00:00Z"));

    assertThat(names(RecipeRanking.similarTo(snapshot, "Xyz", 3)))
        .containsExactly("Also new", "New", "Old");
    assertThat(names(RecipeRanking.similarTo(snapshot, "", 10)))
        .containsExactly("Also new", "New", "Old", "Undated");
    assertThat(names(RecipeRanking.similarTo(snapshot, null, 1))).containsExactly("Also new");
  }

  @Test
  void theOverviewGroupsByFolderThenName() {
    var snapshot =
        snapshot(
            file("file-id-0001", "B", "Z folder", null),
            file("file-id-0002", "A", "Z folder", null),
            file("file-id-0003", "C", "", null),
            file("file-id-0004", "D", "Á folder", null));

    assertThat(names(RecipeRanking.all(snapshot))).containsExactly("C", "D", "A", "B");
  }
}
