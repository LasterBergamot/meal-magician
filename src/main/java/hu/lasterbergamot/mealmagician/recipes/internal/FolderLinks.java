package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipeFile;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a Drive folder id out of what a person pasted: a link in any of the forms Drive shows, or
 * the bare id.
 *
 * <p>Accepted: {@code https://drive.google.com/drive/folders/ID?usp=sharing}, {@code
 * .../drive/u/1/folders/ID}, {@code .../open?id=ID}, and the id alone. Anything else, including a
 * link to another site, is refused, so a pasted address can never make the app ask Google about
 * something it should not. The id must look like a Drive id ({@code RecipeFile.isValidId}), so no
 * odd character reaches a request or a query.
 */
public final class FolderLinks {

  private static final String DRIVE_HOST = "drive.google.com";
  private static final Pattern FOLDER_PATH = Pattern.compile("/folders/([A-Za-z0-9_-]+)/?$");
  private static final Pattern ID_PARAMETER = Pattern.compile("(?:^|&)id=([^&]*)");

  private FolderLinks() {}

  /**
   * Extracts the folder id.
   *
   * @param text what the person pasted, may be {@code null}
   * @return the id, or empty when the text is neither a Drive folder link nor an id
   */
  public static Optional<String> idOf(String text) {
    String trimmed = text == null ? "" : text.strip();
    if (RecipeFile.isValidId(trimmed)) {
      return Optional.of(trimmed);
    }
    URI uri;
    try {
      uri = new URI(trimmed);
    } catch (URISyntaxException notALink) {
      return Optional.empty();
    }
    if (!"https".equalsIgnoreCase(uri.getScheme()) || !DRIVE_HOST.equalsIgnoreCase(uri.getHost())) {
      return Optional.empty();
    }
    Matcher folder = FOLDER_PATH.matcher(uri.getRawPath());
    if (folder.find()) {
      return valid(folder.group(1));
    }
    if (uri.getRawQuery() != null) {
      Matcher parameter = ID_PARAMETER.matcher(uri.getRawQuery());
      if (parameter.find()) {
        return valid(parameter.group(1));
      }
    }
    return Optional.empty();
  }

  private static Optional<String> valid(String id) {
    return RecipeFile.isValidId(id) ? Optional.of(id) : Optional.empty();
  }
}
