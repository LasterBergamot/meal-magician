package hu.lasterbergamot.mealmagician.assistant.internal;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.catalog.RecipeUse;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecipeCodesTest {

  private static final RecipeFile PIE = new RecipeFile("file-id-0001", "Pie.pdf", "");

  @Test
  void aCodeIsStableShortAndDoesNotShowTheFileId() {
    String code = new RecipeCodes(List::of).codeOf(PIE);

    assertThat(code).matches("[0-9a-f]{10}").isEqualTo(new RecipeCodes(List::of).codeOf(PIE));
    assertThat(RecipeCodes.fingerprint("file-id-0002")).isNotEqualTo(code);
  }

  @Test
  void onlyHandedOutCodesLeadToAFileHoweverTheModelSpellsThem() {
    RecipeCodes codes = new RecipeCodes(List::of);
    assertThat(codes.resolve(RecipeCodes.fingerprint(PIE.fileId()))).isEmpty();

    String code = codes.codeOf(PIE);

    assertThat(codes.resolve(" " + code.toUpperCase() + " "))
        .contains(new RecipeCodes.Choice(null, PIE));
    assertThat(codes.resolve(null)).isEmpty();
    assertThat(codes.resolve("file-id-0001")).isEmpty();
  }

  @Test
  void aFileWithNothingLeftOfItsNameIsNoDish() {
    RecipeCodes codes = new RecipeCodes(List::of);

    assertThat(codes.resolve(codes.codeOf(new RecipeFile("file-id-0003", ".pdf", "")))).isEmpty();
  }

  @Test
  void aUsedFileLeadsToItsActiveMealAndNeverToAnArchivedOne() {
    RecipeUse archived = new RecipeUse(PIE.fileId(), 1, "A", true);
    RecipeUse active = new RecipeUse(PIE.fileId(), 2, "B", false);
    RecipeCodes both = new RecipeCodes(() -> List.of(archived, active));
    RecipeCodes gone = new RecipeCodes(() -> List.of(archived));

    assertThat(both.resolve(both.codeOf(PIE))).contains(new RecipeCodes.Choice(2L, null));
    assertThat(gone.resolve(gone.codeOf(PIE))).isEmpty();
  }
}
