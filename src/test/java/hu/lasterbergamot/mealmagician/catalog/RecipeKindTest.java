package hu.lasterbergamot.mealmagician.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The MIME type to kind mapping behind the recipe icons. */
class RecipeKindTest {

  @ParameterizedTest
  @CsvSource({
    "application/vnd.google-apps.document, DOCUMENT",
    "application/msword, DOCUMENT",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document, DOCUMENT",
    "application/vnd.google-apps.spreadsheet, SPREADSHEET",
    "application/vnd.ms-excel, SPREADSHEET",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, SPREADSHEET",
    "application/pdf, PDF",
    "APPLICATION/PDF, PDF",
    "image/jpeg, IMAGE",
    "image/heic, IMAGE",
    "video/mp4, OTHER",
    "application/zip, OTHER"
  })
  void classifiesByMimeType(String mimeType, RecipeKind expected) {
    assertThat(RecipeKind.of(mimeType)).isEqualTo(expected);
  }

  @Test
  void aMissingTypeIsOther() {
    assertThat(RecipeKind.of(null)).isEqualTo(RecipeKind.OTHER);
  }
}
