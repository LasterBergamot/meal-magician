package hu.lasterbergamot.mealmagician.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * A browser that holds a session loads our files without the server opening that session (#212).
 * The session is a database row, and a file request that writes it back while the person signs in
 * puts the old session id back, which signs them out again. It needs a real server, because MockMvc
 * has no session cookie. See {@code NoFlashMapManager}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PublicRequestsLeaveTheSessionAloneTest {

  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  @MockitoSpyBean private JdbcIndexedSessionRepository sessions;

  private final CookieManager cookies = new CookieManager();
  private final HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

  @Test
  void filesNeverOpenTheSession() throws Exception {
    // The login page starts a session (it holds the CSRF token), so the browser now has the cookie.
    assertThat(get("/login")).isEqualTo(200);
    assertThat(cookies.getCookieStore().getCookies())
        .anyMatch(cookie -> cookie.getName().equals("SESSION"));
    assertThat(jdbc.sql("select count(*) from spring_session").query(Long.class).single())
        .isPositive();

    for (String path :
        new String[] {
          "/js/app.js",
          "/js/starting.js",
          "/icons/favicon.svg",
          "/fonts/nunito-latin.woff2",
          "/sw.js"
        }) {
      clearInvocations(sessions);

      assertThat(get(path)).as(path).isEqualTo(200);

      assertThat(mockingDetails(sessions).getInvocations())
          .as(path + " must not use the session")
          .isEmpty();
    }
  }

  private int get(String path) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
    return browser.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
  }
}
