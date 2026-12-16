package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.util.List;
import org.junit.jupiter.api.Test;

class FakeDriveGatewayTest {

  private final FakeDriveGateway drive = new FakeDriveGateway();

  @Test
  void everyFakeIdLooksLikeARealOne() {
    var folder = drive.folder(FakeDriveGateway.ALPHA);
    assertThat(folder).isPresent();
    drive
        .children(List.of(FakeDriveGateway.ALPHA, FakeDriveGateway.BRAVO, FakeDriveGateway.SWEETS))
        .forEach(entry -> assertThat(RecipeFile.isValidId(entry.id())).isTrue());
    for (String id :
        List.of(
            FakeDriveGateway.ALPHA,
            FakeDriveGateway.BRAVO,
            FakeDriveGateway.SWEETS,
            FakeDriveGateway.NOT_SHARED,
            FakeDriveGateway.NOT_YOURS,
            FakeDriveGateway.DOWN)) {
      assertThat(RecipeFile.isValidId(id)).as(id).isTrue();
    }
  }

  @Test
  void aDemoFolderBelongsToWhoeverConnectsItButAnotherOwnersDoesNot() {
    var alpha = drive.folder(FakeDriveGateway.ALPHA).orElseThrow();
    var notYours = drive.folder(FakeDriveGateway.NOT_YOURS).orElseThrow();

    assertThat(drive.isOwnedBy(alpha, "anybody@example.com")).isTrue();
    assertThat(drive.isOwnedBy(notYours, "anybody@example.com")).isFalse();
    assertThat(drive.isOwnedBy(notYours, FakeDriveGateway.SOMEONE_ELSE.toUpperCase())).isTrue();
  }

  @Test
  void anUnsharedFolderIsNotFoundAndAFileIsNotAFolder() {
    assertThat(drive.folder(FakeDriveGateway.NOT_SHARED)).isEmpty();
    assertThat(drive.folder("fakefile-husleves").orElseThrow().folder()).isFalse();
  }

  @Test
  void theDownFolderFailsEveryCall() {
    assertThatThrownBy(() -> drive.folder(FakeDriveGateway.DOWN))
        .isInstanceOf(RecipesUnavailableException.class);
    assertThatThrownBy(() -> drive.children(List.of(FakeDriveGateway.DOWN)))
        .isInstanceOf(RecipesUnavailableException.class);
  }

  @Test
  void childrenAreListedPerParent() {
    assertThat(drive.children(List.of(FakeDriveGateway.ALPHA)))
        .extracting(DriveEntry::name)
        .containsExactly(
            "Sütemények", "Húsleves.pdf", "Gulyásleves", "Rakott krumpli.docx", "Lecsó");
    assertThat(drive.children(List.of(FakeDriveGateway.SWEETS)))
        .extracting(DriveEntry::name)
        .containsExactly("nagyi_sutije.jpg");
  }

  @Test
  void textSearchCoversEveryFolderLikeGoogleDoes() {
    assertThat(drive.textMatches("TEJFOL"))
        .containsExactly("fakefile-rakottkrumpli", "fakefile-tejfolos");
    assertThat(drive.textMatches("nincsilyen")).isEmpty();
  }

  @Test
  void aFileThatDoesNotExistHasNoContent() {
    assertThat(new FakeDriveGateway().content("fakefile-nothere", "application/pdf", 10).status())
        .isEqualTo(DriveContent.Status.MISSING);
  }
}
