package hu.lasterbergamot.mealmagician.e2e;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * Stands between the browser and the app and behaves like Cloud Run while the app is asleep (#212).
 * When awake it passes every request on.
 */
final class SleepyServer implements AutoCloseable {

  /** How the server treats a request. */
  enum Mode {
    /** The app runs: pass everything on. */
    AWAKE,
    /** The app runs behind a slow connection: pages take longer than the worker's patience. */
    SLOW_PAGES,
    /** An instance is starting: every request hangs until the mode changes. */
    HOLDING,
    /** No instance is free: an error from Cloud Run, without any header of the app. */
    REFUSING,
    /** The app runs and has an error of its own, which carries the app's security policy. */
    FAILING
  }

  /** What the page of {@link Mode#FAILING} says. */
  static final String OWN_ERROR = "the app's own error page";

  // Set by the HTTP client or the HTTP server themselves.
  private static final Set<String> NOT_COPIED =
      Set.of(
          "host", "connection", "content-length", "transfer-encoding", "upgrade", "http2-settings");

  private final HttpClient client =
      HttpClient.newBuilder()
          .version(HttpClient.Version.HTTP_1_1)
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();
  private final List<String> paths = new CopyOnWriteArrayList<>();
  private final String target;
  private final HttpServer server;
  private volatile Mode mode = Mode.AWAKE;

  SleepyServer(String target) throws IOException {
    this.target = target;
    this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext("/", this::answer);
    server.start();
  }

  /** The address for the browser; a worker needs "localhost" or https. */
  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  void become(Mode next) {
    mode = next;
  }

  /** The paths asked for so far. */
  List<String> paths() {
    return List.copyOf(paths);
  }

  private void answer(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    paths.add(path);
    try (exchange) {
      while (mode == Mode.HOLDING) {
        Thread.sleep(50);
      }
      if (mode == Mode.SLOW_PAGES && path.equals("/login")) {
        Thread.sleep(3000);
      }
      if (mode == Mode.REFUSING) {
        send(exchange, "The request was aborted because there was no available instance.");
      } else if (mode == Mode.FAILING) {
        exchange.getResponseHeaders().add("Content-Security-Policy", "default-src 'self'");
        send(exchange, OWN_ERROR);
      } else {
        passOn(exchange);
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private static void send(HttpExchange exchange, String text) throws IOException {
    byte[] body = text.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
    exchange.sendResponseHeaders(500, body.length);
    exchange.getResponseBody().write(body);
  }

  private void passOn(HttpExchange exchange) throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(target + exchange.getRequestURI()))
            .method(
                exchange.getRequestMethod(),
                BodyPublishers.ofByteArray(exchange.getRequestBody().readAllBytes()));
    exchange
        .getRequestHeaders()
        .forEach((name, values) -> {
          if (copied(name)) {
            values.forEach(value -> request.header(name, value));
          }
        });
    HttpResponse<byte[]> response = client.send(request.build(), BodyHandlers.ofByteArray());
    response
        .headers()
        .map()
        .forEach((name, values) -> {
          if (copied(name)) {
            values.forEach(value -> exchange.getResponseHeaders().add(name, value));
          }
        });
    byte[] body = response.body();
    exchange.sendResponseHeaders(response.statusCode(), body.length == 0 ? -1 : body.length);
    if (body.length > 0) {
      exchange.getResponseBody().write(body);
    }
  }

  private static boolean copied(String header) {
    return !NOT_COPIED.contains(header.toLowerCase(Locale.ROOT));
  }

  @Override
  public void close() {
    become(Mode.AWAKE);
    server.stop(0);
    client.close();
  }
}
