package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/** The text of a Word file, and the hostile archives that must not be opened. */
class WordTextTest {

  private static final String OPEN = "<w:document xmlns:w=\"urn:w\">";

  private static byte[] zip(String name, byte[] content) throws IOException {
    ByteArrayOutputStream file = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(file)) {
      zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
      zip.write("<Types/>".getBytes(StandardCharsets.UTF_8));
      zip.putNextEntry(new ZipEntry(name));
      zip.write(content);
    }
    return file.toByteArray();
  }

  private static byte[] word(String xml) throws IOException {
    return zip("word/document.xml", xml.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void readsParagraphsTabsAndLineBreaksAndNothingElse() throws IOException {
    byte[] file =
        word(
            OPEN
                + "<!-- a comment --><w:p><w:r><w:t>Rakott </w:t><w:t>krumpli</w:t></w:r></w:p>"
                + "<w:p><w:t>krumpli</w:t><w:tab/><w:t>1 kg</w:t><w:br/><w:t>tojás &amp; só</w:t>"
                + "<w:instrText>FIELD CODE</w:instrText></w:p></w:document>");

    assertThat(WordText.of(file)).contains("Rakott krumpli\nkrumpli 1 kg\ntojás & só");
  }

  @Test
  void aFileThatIsNoWordFileOrIsDamagedOrEmptyHasNoText() throws IOException {
    assertThat(WordText.of("plain text".getBytes(StandardCharsets.UTF_8))).isEmpty();
    assertThat(WordText.of(zip("xl/workbook.xml", new byte[3]))).isEmpty();
    assertThat(WordText.of(word(OPEN + "<w:p>"))).isEmpty();
    assertThat(WordText.of(word(OPEN + "<w:p/></w:document>"))).isEmpty();
    byte[] whole = word(OPEN + "<w:p><w:t>Leves</w:t></w:p></w:document>");
    byte[] cut = java.util.Arrays.copyOf(whole, whole.length / 2);
    assertThat(WordText.of(cut)).isEmpty();
  }

  @Test
  void aDocumentTypeIsRefusedSoNoEntityCanBeUsed() throws IOException {
    byte[] file =
        word(
            "<!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/hostname\">]>"
                + OPEN
                + "<w:p><w:t>Leves &x;</w:t></w:p></w:document>");

    assertThat(WordText.of(file)).isEmpty();
  }

  @Test
  void aTinyArchiveThatUnpacksToMoreThanTheLimitIsRefused() throws IOException {
    byte[] bomb = zip("word/document.xml", new byte[WordText.MAX_UNPACKED + 1]);

    assertThat(bomb.length).isLessThan(100_000);
    assertThat(WordText.of(bomb)).isEmpty();
  }

  @Test
  void anArchiveWithTooManyEntriesIsRefused() throws IOException {
    ByteArrayOutputStream file = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(file)) {
      for (int i = 0; i < WordText.MAX_ENTRIES; i++) {
        zip.putNextEntry(new ZipEntry("junk/" + i));
      }
      zip.putNextEntry(new ZipEntry("word/document.xml"));
      zip.write(
          (OPEN + "<w:p><w:t>Leves</w:t></w:p></w:document>").getBytes(StandardCharsets.UTF_8));
    }

    assertThat(WordText.of(file.toByteArray())).isEmpty();
  }
}
