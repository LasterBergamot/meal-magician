package hu.lasterbergamot.mealmagician.assistant.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import hu.lasterbergamot.mealmagician.assistant.ModelUnavailableException;
import hu.lasterbergamot.mealmagician.assistant.RecipeUnreadableException;
import hu.lasterbergamot.mealmagician.assistant.SpendCapExceededException;
import hu.lasterbergamot.mealmagician.assistant.internal.RecipeReadTool.OpenedRecipe;
import hu.lasterbergamot.mealmagician.assistant.internal.RecipeReadTool.Status;
import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import hu.lasterbergamot.mealmagician.recipes.RecipeContent;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The chat's tool that opens a recipe: which files it opens, how many, and how it fails. */
class RecipeReadToolTest {

  private static final RecipeFile FILE =
      new RecipeFile("file-id-0001", "Lecsó\n.pdf", "application/pdf");

  private final RecipeReader reader = mock(RecipeReader.class);
  private final RecipeCodes codes = new RecipeCodes(List::of);
  private final RecipeReadTool tool = new RecipeReadTool(1, 2, codes, reader);

  @Test
  void aFileFoundInThisRequestIsOpenedByItsCode() {
    when(reader.text(1, 2, FILE.fileId())).thenReturn("1 kg paprika");

    OpenedRecipe opened = tool.readRecipe(codes.codeOf(FILE));

    assertThat(opened.status()).isEqualTo(Status.OK);
    assertThat(opened.name()).isEqualTo("Lecsó .pdf");
    assertThat(opened.text()).isEqualTo("1 kg paprika");
    assertThat(opened).hasToString("OpenedRecipe[OK]");
  }

  @Test
  void aCodeThatWasNotHandedOutOpensNothing() {
    for (String code :
        new String[] {null, "", RecipeCodes.fingerprint(FILE.fileId()), FILE.fileId()}) {
      assertThat(tool.readRecipe(code)).isEqualTo(OpenedRecipe.failed(Status.UNKNOWN_CODE));
    }
    verify(reader, never()).text(anyLong(), anyLong(), any());
  }

  @Test
  void atMostTwoRecipesAreOpenedInOneRequest() {
    String code = codes.codeOf(FILE);

    assertThat(Stream.generate(() -> tool.readRecipe(code).status()).limit(3))
        .containsExactly(Status.OK, Status.OK, Status.LIMIT_REACHED);
    verify(reader, times(2)).text(1, 2, FILE.fileId());
  }

  @ParameterizedTest
  @CsvSource({
    "MISSING, UNREADABLE",
    "UNSUPPORTED, UNREADABLE",
    "TOO_LARGE, UNREADABLE",
    "BLOCKED, UNREADABLE",
    "DAMAGED, UNREADABLE",
    "UNAVAILABLE, UNAVAILABLE"
  })
  void aFileThatCannotBeReadIsAStatus(RecipeContent.Reason reason, Status expected) {
    doThrow(new RecipeUnreadableException(reason)).when(reader).text(1, 2, FILE.fileId());

    assertThat(tool.readRecipe(codes.codeOf(FILE))).isEqualTo(OpenedRecipe.failed(expected));
  }

  @Test
  void aFailingModelOrAUsedUpAllowanceIsAStatusToo() {
    String code = codes.codeOf(FILE);
    doThrow(new ModelUnavailableException("down")).when(reader).text(1, 2, FILE.fileId());
    assertThat(tool.readRecipe(code).status()).isEqualTo(Status.UNAVAILABLE);

    doThrow(new SpendCapExceededException(1, 1)).when(reader).text(1, 2, FILE.fileId());
    assertThat(tool.readRecipe(code).status()).isEqualTo(Status.UNAVAILABLE);
  }
}
