package hu.lasterbergamot.mealmagician.recipes.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.lasterbergamot.mealmagician.catalog.RecipesUnavailableException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * The real Drive client against a mock server: never Google. Every request it makes is recorded and
 * checked: only {@code GET}, only {@code /drive/v3/files} and {@code /drive/v3/files/{id}}, never
 * {@code alt=media} and never an {@code /export} route.
 */
class GoogleDriveGatewayTest {

  private static final String ID = "1AbC_dEf-GhIjKlMn";

  private final List<ClientHttpRequest> requests = new ArrayList<>();
  private final Deque<ResponseCreator> answers = new ArrayDeque<>();
  private GoogleDriveGateway gateway;

  private GoogleDriveGateway gatewayWith(RecipesProperties properties) {
    RestClient.Builder builder = RestClient.builder().baseUrl(GoogleDriveGateway.BASE_URL);
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    server
        .expect(ExpectedCount.manyTimes(), requests::add)
        .andRespond(request -> answers.removeFirst().createResponse(request));
    return new GoogleDriveGateway(builder.build(), () -> "test-token", properties);
  }

  private static RecipesProperties properties(int maxFiles, int maxFolders) {
    return new RecipesProperties(
        true,
        "x",
        Duration.ofSeconds(5),
        Duration.ofMinutes(10),
        Duration.ofMinutes(1),
        maxFiles,
        maxFolders);
  }

  @BeforeEach
  void setUp() {
    gateway = gatewayWith(properties(2000, 200));
  }

  private void answer(String json) {
    answers.add(MockRestResponseCreators.withSuccess(json, MediaType.APPLICATION_JSON));
  }

  private void answer(HttpStatus status) {
    answers.add(MockRestResponseCreators.withStatus(status).body("{\"error\":\"secret-detail\"}"));
  }

  private static String param(ClientHttpRequest request, String name) {
    var values = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().get(name);
    return values == null ? null : UriUtils.decode(values.get(0), StandardCharsets.UTF_8);
  }

  @Test
  void readsAFolderWithItsOwnerAndSendsTheToken() {
    answer(
        """
        {"id":"%s","name":"Receptek","mimeType":"application/vnd.google-apps.folder",
         "owners":[{"emailAddress":"Owner@Example.com"}]}
        """
            .formatted(ID));

    DriveFolder folder = gateway.folder(ID).orElseThrow();

    assertThat(folder.id()).isEqualTo(ID);
    assertThat(folder.name()).isEqualTo("Receptek");
    assertThat(folder.ownerEmail()).isEqualTo("Owner@Example.com");
    assertThat(folder.folder()).isTrue();
    ClientHttpRequest request = requests.get(0);
    assertThat(request.getMethod()).isEqualTo(HttpMethod.GET);
    assertThat(request.getURI().getPath()).isEqualTo("/drive/v3/files/" + ID);
    assertThat(param(request, "fields")).isEqualTo("id,name,mimeType,owners(emailAddress)");
    assertThat(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION))
        .isEqualTo("Bearer test-token");
  }

  @Test
  void aFileIsNotAFolderAndAMissingOwnerIsEmpty() {
    answer("{\"id\":\"" + ID + "\",\"name\":\"x.pdf\",\"mimeType\":\"application/pdf\"}");

    DriveFolder folder = gateway.folder(ID).orElseThrow();

    assertThat(folder.folder()).isFalse();
    assertThat(folder.ownerEmail()).isEmpty();
  }

  @Test
  void anEmptyOwnersListIsNoOwner() {
    answer("{\"id\":\"" + ID + "\",\"name\":\"x\",\"mimeType\":\"y\",\"owners\":[]}");

    assertThat(gateway.folder(ID).orElseThrow().ownerEmail()).isEmpty();
  }

  @Test
  void aFolderThatIsNotSharedIsEmpty() {
    answer(HttpStatus.NOT_FOUND);

    assertThat(gateway.folder(ID)).isEmpty();
  }

  @Test
  void anIdWithOddCharactersStaysOneEncodedPathSegment() {
    answer(HttpStatus.NOT_FOUND);

    gateway.folder("a/b?alt=media");

    assertThat(requests.get(0).getURI().getRawPath())
        .isEqualTo("/drive/v3/files/a%2Fb%3Falt%3Dmedia");
    assertThat(param(requests.get(0), "alt")).isNull();
  }

  @Test
  void aFailureStatusIsReportedWithTheStatusOnly() {
    answer(HttpStatus.FORBIDDEN);

    assertThatThrownBy(() -> gateway.folder(ID))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive answered with status 403")
        .hasNoCause();
  }

  @Test
  void aServerErrorOnAListingIsReportedWithTheStatusOnly() {
    answer(HttpStatus.INTERNAL_SERVER_ERROR);

    assertThatThrownBy(() -> gateway.children(List.of(ID)))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive answered with status 500");
  }

  @Test
  void aNotFoundOnAListingIsUnavailableNotEmpty() {
    answer(HttpStatus.NOT_FOUND);

    assertThatThrownBy(() -> gateway.textMatches("leves"))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive answered with status 404");
  }

  @Test
  void aNetworkFailureIsUnavailableWithoutTheCause() {
    answers.add(request -> {
      throw new IOException("connection to secret-host reset");
    });

    assertThatThrownBy(() -> gateway.folder(ID))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive did not answer")
        .hasNoCause();
  }

  @Test
  void anUnreadableOrEmptyAnswerIsUnavailable() {
    answer("<<< not json");
    answer("  ");
    answers.add(MockRestResponseCreators.withStatus(HttpStatus.OK));

    assertThatThrownBy(() -> gateway.folder(ID))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive's answer could not be read");
    assertThatThrownBy(() -> gateway.folder(ID))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive's answer could not be read");
    assertThatThrownBy(() -> gateway.folder(ID))
        .isInstanceOf(RecipesUnavailableException.class)
        .hasMessage("Drive's answer could not be read");
  }

  @Test
  void listsChildrenFollowingPagesAndReadingEveryField() {
    answer(
        """
        {"nextPageToken":"page-2","files":[
          {"id":"file-id-0001","name":"Húsleves.pdf","mimeType":"application/pdf",
           "parents":["other-parent","parent-one"],"modifiedTime":"2026-04-02T10:00:00.000Z"},
          {"id":"folder-id-01","name":"Sütemények","mimeType":"application/vnd.google-apps.folder",
           "parents":["parent-one"]}]}
        """);
    answer(
        """
        {"files":[
          {"id":"short-id-001","name":"Link","mimeType":"application/vnd.google-apps.shortcut",
           "parents":["parent-two"],"modifiedTime":"garbage",
           "shortcutDetails":{"targetId":"target-id-01","targetMimeType":"application/pdf"}},
          {"id":"file-id-0002","name":"Orphan","mimeType":"text/plain","parents":["somewhere-else"]}]}
        """);

    List<DriveEntry> entries = gateway.children(List.of("parent-one", "parent-two", "parent-one"));

    assertThat(entries).hasSize(4);
    DriveEntry file = entries.get(0);
    assertThat(file.name()).isEqualTo("Húsleves.pdf");
    assertThat(file.parentId()).isEqualTo("parent-one");
    assertThat(file.modifiedTime()).isEqualTo(Instant.parse("2026-04-02T10:00:00Z"));
    assertThat(file.isFolder()).isFalse();
    assertThat(entries.get(1).isFolder()).isTrue();
    assertThat(entries.get(1).modifiedTime()).isNull();
    DriveEntry shortcut = entries.get(2);
    assertThat(shortcut.isShortcut()).isTrue();
    assertThat(shortcut.shortcutTargetId()).isEqualTo("target-id-01");
    assertThat(shortcut.shortcutTargetMimeType()).isEqualTo("application/pdf");
    assertThat(shortcut.modifiedTime()).isNull();
    assertThat(entries.get(3).parentId()).isEmpty();
    assertThat(requests).hasSize(2);
    assertThat(param(requests.get(0), "q"))
        .isEqualTo("trashed = false and ('parent-one' in parents or 'parent-two' in parents)");
    assertThat(param(requests.get(0), "pageSize")).isEqualTo("1000");
    assertThat(param(requests.get(0), "pageToken")).isNull();
    assertThat(param(requests.get(1), "pageToken")).isEqualTo("page-2");
    assertThat(param(requests.get(0), "fields"))
        .contains("shortcutDetails(targetId,targetMimeType)");
  }

  @Test
  void aListingWithNoFilesIsEmpty() {
    answer("{}");

    assertThat(gateway.children(List.of(ID))).isEmpty();
  }

  @Test
  void splitsManyParentsIntoQueriesOfAtMostFifty() {
    answer("{}");
    answer("{}");
    List<String> parents = IntStream.range(0, 51).mapToObj(i -> "parent-id-" + i).toList();

    gateway.children(parents);

    assertThat(requests).hasSize(2);
    assertThat(param(requests.get(0), "q").split(" in parents", -1)).hasSize(51);
    assertThat(param(requests.get(1), "q"))
        .isEqualTo("trashed = false and ('parent-id-50' in parents)");
  }

  @Test
  void stopsReadingWhenTheLimitIsPassed() {
    gateway = gatewayWith(properties(1, 0));
    answer(
        """
        {"nextPageToken":"more","files":[
          {"id":"file-id-0001","name":"a","mimeType":"x","parents":["p"]},
          {"id":"file-id-0002","name":"b","mimeType":"x","parents":["p"]}]}
        """);
    answer("{}");

    assertThat(gateway.children(List.of("p", "q"))).hasSize(2);
    assertThat(requests).hasSize(1);
  }

  @Test
  void laterChunksAreNotAskedForOnceTheLimitIsPassed() {
    gateway = gatewayWith(properties(1, 0));
    answer(
        """
        {"files":[
          {"id":"file-id-0001","name":"a","mimeType":"x","parents":["parent-id-0"]},
          {"id":"file-id-0002","name":"b","mimeType":"x","parents":["parent-id-0"]}]}
        """);
    answer("{}");
    List<String> parents = IntStream.range(0, 51).mapToObj(i -> "parent-id-" + i).toList();

    assertThat(gateway.children(parents)).hasSize(2);
    assertThat(requests).hasSize(1);
  }

  @Test
  void textSearchEscapesQuotesAndBackslashes() {
    answer("{\"files\":[{\"id\":\"file-id-0001\"},{\"id\":\"file-id-0002\"}]}");

    var found = gateway.textMatches("it's \\ x");

    assertThat(found).containsExactly("file-id-0001", "file-id-0002");
    assertThat(param(requests.get(0), "q"))
        .isEqualTo("fullText contains 'it\\'s \\\\ x' and trashed = false");
    assertThat(param(requests.get(0), "fields")).isEqualTo("nextPageToken,files(id)");
  }

  @Test
  void textSearchReadsAtMostThreePages() {
    for (int page = 1; page <= 4; page++) {
      answer(
          "{\"nextPageToken\":\"t" + page + "\",\"files\":[{\"id\":\"file-id-000" + page + "\"}]}");
    }

    var found = gateway.textMatches("leves");

    assertThat(found).hasSize(3);
    assertThat(requests).hasSize(3);
    assertThat(param(requests.get(2), "pageToken")).isEqualTo("t2");
  }

  @Test
  void queryTextEscapingIsExact() {
    assertThat(GoogleDriveGateway.escape("plain")).isEqualTo("plain");
    assertThat(GoogleDriveGateway.escape("a'b\\c")).isEqualTo("a\\'b\\\\c");
  }

  @Test
  void everyRequestIsAGetOfFilesAndNeverDownloadsOrExports() {
    answer("{\"id\":\"" + ID + "\",\"name\":\"n\",\"mimeType\":\"m\"}");
    answer("{\"nextPageToken\":\"x\",\"files\":[{\"id\":\"file-id-0001\"}]}");
    answer("{}");
    answer("{\"files\":[{\"id\":\"file-id-0001\"}]}");

    gateway.folder(ID);
    gateway.children(List.of(ID));
    gateway.textMatches("leves");

    assertThat(requests).hasSize(4);
    for (ClientHttpRequest request : requests) {
      URI uri = request.getURI();
      assertThat(request.getMethod()).isEqualTo(HttpMethod.GET);
      assertThat(uri.getRawPath()).matches("/drive/v3/files(/[A-Za-z0-9_-]+)?");
      assertThat(uri.getRawPath()).doesNotContain("export");
      assertThat(uri.getRawQuery()).doesNotContain("alt=");
      assertThat(param(request, "alt")).isNull();
    }
  }

  @Test
  void theFactoryBuildsARealGatewayWithoutCallingAnything() {
    assertThat(GoogleDriveGateway.create(properties(2000, 200), () -> "t")).isNotNull();
  }
}
