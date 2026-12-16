package hu.lasterbergamot.mealmagician.recipes.internal;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The real Drive client: a few read-only calls to the Drive v3 API.
 *
 * <p><b>What it can never do.</b> It only sends {@code GET} requests, so it cannot change anything.
 * Only {@link #content} reads what is inside a file ({@code alt=media}, or {@code /export} for a
 * Google Doc), one file per call; every other method asks for names and types. {@code
 * GoogleDriveGatewayTest} checks every request it makes.
 *
 * <p><b>Privacy.</b> The search text goes to Google inside the query. Ids, names, queries and
 * addresses are never logged and never put in an exception message: a failure becomes a {@link
 * RecipesUnavailableException} with the HTTP status at most, and without a cause (the cause's
 * message would repeat the request).
 *
 * <p>Not a Spring component on its own: {@link DriveConfig} creates it when the module is on and
 * the {@code fake-drive} profile is not.
 */
public final class GoogleDriveGateway implements DriveGateway {

  private static final String FILES = "/drive/v3/files";
  private static final String ONE_FILE = FILES + "/{id}";

  /** The type of a Google Doc, which has no bytes of its own and must be exported. */
  public static final String GOOGLE_DOC = "application/vnd.google-apps.document";

  /** Drive's own largest page. */
  static final int PAGE_SIZE = 1000;

  /** How many folders one query may name; longer queries are refused by Google at some size. */
  static final int MAX_PARENTS = 50;

  /** How much of an error answer is read to find its reason. */
  private static final int MAX_ERROR_BYTES = 4096;

  /** How many pages of text matches are read; the rest is not asked for. */
  static final int MAX_TEXT_PAGES = 3;

  private static final String FOLDER_FIELDS = "id,name,mimeType,owners(emailAddress)";
  private static final String CHILD_FIELDS =
      "nextPageToken,files(id,name,mimeType,parents,modifiedTime,"
          + "shortcutDetails(targetId,targetMimeType))";
  private static final String ID_FIELDS = "nextPageToken,files(id)";

  private final RestClient client;
  private final RestClient contentClient;
  private final AccessTokens tokens;
  private final int entryLimit;
  private final JsonMapper json = JsonMapper.builder().build();

  /** The Google APIs host the real client talks to. */
  static final String BASE_URL = "https://www.googleapis.com";

  /**
   * Builds the real gateway with connect and read timeouts from the settings.
   *
   * @param properties the module's settings
   * @param tokens the source of access tokens
   * @return the gateway; creating it makes no call
   */
  public static GoogleDriveGateway create(RecipesProperties properties, AccessTokens tokens) {
    HttpClient http = HttpClient.newBuilder().connectTimeout(properties.timeout()).build();
    return new GoogleDriveGateway(
        client(http, properties.timeout()),
        client(http, properties.contentTimeout()),
        tokens,
        properties);
  }

  private static RestClient client(HttpClient http, Duration readTimeout) {
    JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
    requests.setReadTimeout(readTimeout);
    return RestClient.builder().baseUrl(BASE_URL).requestFactory(requests).build();
  }

  /**
   * Creates the gateway.
   *
   * @param client a client whose base URL is the Google APIs host and whose timeouts are set
   * @param contentClient the same with a longer read timeout, for {@link #content}
   * @param tokens the source of access tokens
   * @param properties the module's settings; their file and folder limits cap how many items one
   *     listing reads, so a huge folder cannot be read to the end
   */
  public GoogleDriveGateway(
      RestClient client,
      RestClient contentClient,
      AccessTokens tokens,
      RecipesProperties properties) {
    this.client = client;
    this.contentClient = contentClient;
    this.tokens = tokens;
    this.entryLimit = properties.maxFiles() + properties.maxFolders() + 1;
  }

  @Override
  public Optional<DriveFolder> folder(String id) {
    JsonNode node;
    try {
      node =
          read(builder ->
              builder
                  .path(ONE_FILE)
                  .queryParam("fields", "{fields}")
                  .build(Map.of("id", id, "fields", FOLDER_FIELDS)));
    } catch (NotFound missing) {
      return Optional.empty();
    }
    JsonNode owners = node.path("owners");
    String owner = owners.isArray() && !owners.isEmpty() ? text(owners.get(0), "emailAddress") : "";
    return Optional.of(
        new DriveFolder(
            text(node, "id"),
            text(node, "name"),
            owner,
            DriveEntry.FOLDER.equals(text(node, "mimeType"))));
  }

  @Override
  public List<DriveEntry> children(Collection<String> parentIds) {
    List<String> ids = new ArrayList<>(new LinkedHashSet<>(parentIds));
    List<DriveEntry> entries = new ArrayList<>();
    for (int from = 0; from < ids.size() && entries.size() < entryLimit; from += MAX_PARENTS) {
      List<String> chunk = ids.subList(from, Math.min(ids.size(), from + MAX_PARENTS));
      String query = "trashed = false and (" + parentClause(chunk) + ")";
      String page = null;
      do {
        JsonNode root = list(query, CHILD_FIELDS, page);
        for (JsonNode file : root.path("files")) {
          entries.add(entry(file, chunk));
        }
        page = nextPage(root);
      } while (page != null && entries.size() < entryLimit);
    }
    return entries;
  }

  @Override
  public Set<String> textMatches(String text) {
    String query = "fullText contains '" + escape(text) + "' and trashed = false";
    Set<String> found = new LinkedHashSet<>();
    String page = null;
    for (int pages = 0; pages < MAX_TEXT_PAGES; pages++) {
      JsonNode root = list(query, ID_FIELDS, page);
      for (JsonNode file : root.path("files")) {
        found.add(text(file, "id"));
      }
      page = nextPage(root);
      if (page == null) {
        break;
      }
    }
    return found;
  }

  @Override
  public DriveContent content(String id, String mimeType, int maxBytes) {
    String token = tokens.accessToken();
    try {
      return contentClient
          .get()
          .uri(builder ->
              GOOGLE_DOC.equals(mimeType)
                  ? builder
                      .path(ONE_FILE + "/export")
                      .queryParam("mimeType", "text/plain")
                      .build(Map.of("id", id))
                  : builder.path(ONE_FILE).queryParam("alt", "media").build(Map.of("id", id)))
          .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
          .exchange((request, response) -> contentOf(response, maxBytes));
    } catch (RestClientException failure) {
      throw new RecipesUnavailableException("Drive did not answer", null);
    }
  }

  private DriveContent contentOf(ClientHttpResponse response, int maxBytes) throws IOException {
    int status = response.getStatusCode().value();
    if (status == HttpStatus.OK.value()) {
      // One byte more than allowed tells a file at the limit from one over it.
      byte[] bytes = response.getBody().readNBytes(maxBytes + 1);
      return bytes.length > maxBytes
          ? DriveContent.none(DriveContent.Status.TOO_LARGE)
          : DriveContent.of(bytes);
    }
    if (status == HttpStatus.NOT_FOUND.value()) {
      return DriveContent.none(DriveContent.Status.MISSING);
    }
    if (status == HttpStatus.FORBIDDEN.value()) {
      // Drive also answers 403 when the app asks too often, so the reason decides.
      String body =
          new String(response.getBody().readNBytes(MAX_ERROR_BYTES), StandardCharsets.UTF_8);
      if (body.contains("cannotDownload") || body.contains("cannotExport")) {
        return DriveContent.none(DriveContent.Status.BLOCKED);
      }
      if (body.contains("exportSizeLimitExceeded")) {
        return DriveContent.none(DriveContent.Status.TOO_LARGE);
      }
    }
    throw new RecipesUnavailableException("Drive answered with status " + status, null);
  }

  /**
   * Escapes a text for use inside a single-quoted string of a Drive query: backslash and the quote
   * itself get a backslash in front. Anything else is literal.
   *
   * @param text the raw text
   * @return the escaped text, without the surrounding quotes
   */
  static String escape(String text) {
    return text.replace("\\", "\\\\").replace("'", "\\'");
  }

  private static String parentClause(List<String> parents) {
    List<String> clauses = new ArrayList<>();
    for (String parent : parents) {
      clauses.add("'" + escape(parent) + "' in parents");
    }
    return String.join(" or ", clauses);
  }

  private static DriveEntry entry(JsonNode file, List<String> queriedParents) {
    String parent = "";
    for (JsonNode candidate : file.path("parents")) {
      if (queriedParents.contains(candidate.asString())) {
        parent = candidate.asString();
        break;
      }
    }
    JsonNode shortcut = file.path("shortcutDetails");
    return new DriveEntry(
        text(file, "id"),
        text(file, "name"),
        text(file, "mimeType"),
        parent,
        time(text(file, "modifiedTime")),
        text(shortcut, "targetId"),
        text(shortcut, "targetMimeType"));
  }

  private JsonNode list(String query, String fields, String pageToken) {
    return read(builder -> {
      UriBuilder uri =
          builder
              .path(FILES)
              .queryParam("q", "{q}")
              .queryParam("fields", "{fields}")
              .queryParam("pageSize", PAGE_SIZE);
      if (pageToken == null) {
        return uri.build(Map.of("q", query, "fields", fields));
      }
      return uri.queryParam("pageToken", "{pageToken}")
          .build(Map.of("q", query, "fields", fields, "pageToken", pageToken));
    });
  }

  private static String nextPage(JsonNode root) {
    String token = text(root, "nextPageToken");
    return token.isEmpty() ? null : token;
  }

  /** Runs one GET and parses the answer; every failure is folded into one safe exception. */
  private JsonNode read(Function<UriBuilder, URI> uri) {
    String token = tokens.accessToken();
    try {
      String body =
          client
              .get()
              .uri(uri)
              .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
              .retrieve()
              .body(String.class);
      if (body == null || body.isBlank()) {
        throw new RecipesUnavailableException("Drive's answer could not be read", null);
      }
      return json.readTree(body);
    } catch (HttpClientErrorException.NotFound missing) {
      throw new NotFound();
    } catch (RestClientResponseException failure) {
      throw new RecipesUnavailableException(
          "Drive answered with status " + failure.getStatusCode().value(), null);
    } catch (RestClientException failure) {
      throw new RecipesUnavailableException("Drive did not answer", null);
    } catch (JacksonException failure) {
      throw new RecipesUnavailableException("Drive's answer could not be read", null);
    }
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.path(field);
    return value.isString() ? value.asString() : "";
  }

  private static Instant time(String value) {
    if (value.isEmpty()) {
      return null;
    }
    try {
      return OffsetDateTime.parse(value).toInstant();
    } catch (DateTimeParseException unreadable) {
      return null;
    }
  }

  /** Drive's 404 on a single item: not an error for {@link #folder}, which turns it into empty. */
  private static final class NotFound extends RecipesUnavailableException {

    private static final long serialVersionUID = 1L;

    NotFound() {
      super("Drive answered with status 404", null);
    }
  }
}
