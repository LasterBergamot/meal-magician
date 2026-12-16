package hu.lasterbergamot.mealmagician.recipes.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Takes the plain text out of a Word file ({@code .docx}), because Gemini does not read that format
 * (#231). A {@code .docx} is a ZIP archive whose {@code word/document.xml} holds the text in {@code
 * t} elements, with one {@code p} element per paragraph; that is all this class looks at, so
 * headers, comments and pictures are left out.
 *
 * <p><b>The file is untrusted.</b> A tiny archive can unpack to gigabytes, and an XML file can ask
 * the parser to fetch other files. So the archive is read in memory and never written to disk, the
 * number of entries and the unpacked size are limited, and a document type declaration is refused.
 */
public final class WordText {

  /** The entry of the archive that holds the document's text. */
  private static final String DOCUMENT = "word/document.xml";

  /** The most entries looked at; a Word file has a few dozen. */
  static final int MAX_ENTRIES = 1000;

  /** The most bytes unpacked, over all the entries up to the document's text. */
  static final int MAX_UNPACKED = 20 * 1024 * 1024;

  private static final int BUFFER = 8192;

  private WordText() {}

  /**
   * Reads the text of a Word file.
   *
   * @param file the file's bytes
   * @return the text, one line per paragraph; empty when the file is damaged, is no Word file or
   *     goes over a limit
   */
  public static Optional<String> of(byte[] file) {
    try {
      return document(file).map(WordText::text).filter(text -> !text.isBlank());
    } catch (IOException | IllegalArgumentException damaged) {
      return Optional.empty();
    }
  }

  private static Optional<byte[]> document(byte[] file) throws IOException {
    int unpacked = 0;
    byte[] buffer = new byte[BUFFER];
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
      for (int entries = 0; entries < MAX_ENTRIES; entries++) {
        ZipEntry entry = zip.getNextEntry();
        if (entry == null) {
          break;
        }
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        boolean wanted = DOCUMENT.equals(entry.getName());
        // Every entry is read through, because skipping one unpacks it just the same.
        for (int read = zip.read(buffer); read >= 0; read = zip.read(buffer)) {
          unpacked += read;
          if (unpacked > MAX_UNPACKED) {
            return Optional.empty();
          }
          if (wanted) {
            content.write(buffer, 0, read);
          }
        }
        if (wanted) {
          return Optional.of(content.toByteArray());
        }
      }
    }
    return Optional.empty();
  }

  private static String text(byte[] xml) {
    XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    StringBuilder text = new StringBuilder();
    boolean inText = false;
    try {
      XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(xml));
      while (reader.hasNext()) {
        switch (reader.next()) {
          case XMLStreamConstants.DTD ->
              throw new IllegalArgumentException("a document type is not allowed");
          case XMLStreamConstants.START_ELEMENT -> inText = "t".equals(reader.getLocalName());
          case XMLStreamConstants.END_ELEMENT -> {
            inText = false;
            text.append(separator(reader.getLocalName()));
          }
          case XMLStreamConstants.CHARACTERS -> text.append(inText ? reader.getText() : "");
          default -> {
            // Comments and processing instructions hold no text of the document.
          }
        }
      }
    } catch (XMLStreamException damaged) {
      throw new IllegalArgumentException("not readable as XML");
    }
    return text.toString().strip();
  }

  /** What follows an element in the text: a paragraph or a line break ends a line. */
  private static String separator(String element) {
    return switch (element) {
      case "p", "br" -> "\n";
      case "tab" -> " ";
      default -> "";
    };
  }
}
