package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DriveFolderTest {

  private static DriveFolder ownedBy(String owner) {
    return new DriveFolder("folder-id-001", "Receptek", owner, true);
  }

  @Test
  void theOwnerMatchesTrimmedAndIgnoringCase() {
    assertThat(ownedBy(" Owner@Example.com ").ownedBy("  owner@example.COM")).isTrue();
  }

  @Test
  void anotherAddressDoesNotMatch() {
    assertThat(ownedBy("owner@example.com").ownedBy("other@example.com")).isFalse();
  }

  @Test
  void noOwnerOrNoAddressNeverMatches() {
    assertThat(ownedBy("").ownedBy("")).isFalse();
    assertThat(ownedBy("  ").ownedBy("a@example.com")).isFalse();
    assertThat(ownedBy("owner@example.com").ownedBy(null)).isFalse();
  }

  @Test
  void theRealGatewaysDefaultComparesTheAddresses() {
    DriveGateway drive = new ScriptedDrive();

    assertThat(drive.isOwnedBy(ownedBy("owner@example.com"), "OWNER@example.com")).isTrue();
    assertThat(drive.isOwnedBy(ownedBy("owner@example.com"), "x@example.com")).isFalse();
  }
}
