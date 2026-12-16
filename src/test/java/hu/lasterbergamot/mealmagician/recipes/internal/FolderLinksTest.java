package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class FolderLinksTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "https://drive.google.com/drive/folders/1AbC_dEf-GhIjKlMn?usp=sharing | 1AbC_dEf-GhIjKlMn",
        "https://drive.google.com/drive/u/1/folders/1AbC_dEf-GhIjKlMn | 1AbC_dEf-GhIjKlMn",
        "https://drive.google.com/drive/folders/1AbC_dEf-GhIjKlMn/ | 1AbC_dEf-GhIjKlMn",
        "https://drive.google.com/open?id=1AbC_dEf-GhIjKlMn | 1AbC_dEf-GhIjKlMn",
        "https://drive.google.com/open?usp=x&id=1AbC_dEf-GhIjKlMn | 1AbC_dEf-GhIjKlMn",
        "  1AbC_dEf-GhIjKlMn  | 1AbC_dEf-GhIjKlMn",
        "HTTPS://Drive.Google.com/drive/folders/1AbC_dEf-GhIjKlMn | 1AbC_dEf-GhIjKlMn",
      })
  void readsTheFolderIdFromEveryForm(String text, String id) {
    assertThat(FolderLinks.idOf(text)).contains(id);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "https://example.com",
        "https://example.com/drive/folders/1AbC_dEf-GhIjKlMn",
        "http://drive.google.com/drive/folders/1AbC_dEf-GhIjKlMn",
        "https://drive.google.com/drive/my-drive",
        "https://drive.google.com/open?usp=sharing",
        "https://drive.google.com/open?id=short",
        "https://drive.google.com/drive/folders/short",
        "https://drive.google.com",
        "short",
        "not a link at all %%",
        "mailto:someone",
        "has space 1AbC_dEf-GhIjKlMn",
      })
  void refusesAnythingElse(String text) {
    assertThat(FolderLinks.idOf(text)).isEmpty();
  }
}
