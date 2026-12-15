package hu.lasterbergamot.mealmagician.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The installable-app files (D5): manifest, icons, service worker, and the vendored scripts. */
@WebSliceTest
class PwaAssetsTest {

  @Autowired private MockMvc mvc;

  @Test
  void servesTheManifestAsManifestJson() throws Exception {
    mvc.perform(get("/manifest.webmanifest"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("application/manifest+json"));
  }

  @Test
  void manifestDeclaresAnInstallableApp() throws Exception {
    String body =
        mvc.perform(get("/manifest.webmanifest")).andReturn().getResponse().getContentAsString();

    JsonNode manifest = new ObjectMapper().readTree(body);
    assertThat(manifest.get("display").asText()).isEqualTo("standalone");
    assertThat(manifest.get("start_url").asText()).isEqualTo("/");
    assertThat(manifest.get("theme_color").asText()).isEqualTo("#6d3fe0");
    assertThat(manifest.get("background_color").asText()).isEqualTo("#f8f5ff");
    List<String> purposes = new ArrayList<>();
    for (JsonNode icon : manifest.get("icons")) {
      purposes.add(icon.get("sizes").asText() + " " + icon.get("purpose").asText());
      mvc.perform(get(icon.get("src").asText()))
          .andExpect(status().isOk())
          .andExpect(content().contentType(MediaType.IMAGE_PNG));
    }
    assertThat(purposes).contains("192x192 any", "512x512 any", "512x512 maskable");
  }

  @Test
  void servesTheServiceWorkerAsJavaScriptFromTheRoot() throws Exception {
    String javascript =
        mvc.perform(get("/sw.js"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentType();

    assertThat(javascript).containsAnyOf("text/javascript", "application/javascript");
  }

  @Test
  void serviceWorkerCachesStaticFilesOnly() throws Exception {
    String worker = mvc.perform(get("/sw.js")).andReturn().getResponse().getContentAsString();

    assertThat(worker).contains("css|js|icons|fonts").doesNotContain("text/html");
  }

  @Test
  void manifestListsShortcutsToPlanMealsAndOccasionsWithServedIcons() throws Exception {
    String body =
        mvc.perform(get("/manifest.webmanifest")).andReturn().getResponse().getContentAsString();

    JsonNode manifest = new ObjectMapper().readTree(body);
    List<String> urls = new ArrayList<>();
    for (JsonNode shortcut : manifest.get("shortcuts")) {
      String url = shortcut.get("url").asText();
      urls.add(url);
      assertThat(url).startsWith("/");
      assertThat(shortcut.get("name").asText()).isNotBlank();
      for (JsonNode icon : shortcut.get("icons")) {
        mvc.perform(get(icon.get("src").asText())).andExpect(status().isOk());
      }
    }
    assertThat(urls).containsExactly("/plan", "/meals", "/occasions");
    assertThat(manifest.get("categories")).extracting(JsonNode::asText).contains("food");
  }

  @Test
  void serviceWorkerPatternNeverMatchesSharePaths() throws Exception {
    String worker = mvc.perform(get("/sw.js")).andReturn().getResponse().getContentAsString();

    Matcher declaration = Pattern.compile("STATIC_PATHS = /(.+)/;").matcher(worker);
    assertThat(declaration.find()).as("STATIC_PATHS regex in sw.js").isTrue();
    Pattern cached = Pattern.compile(declaration.group(1).replace("\\/", "/"));
    for (String path : List.of("/share/abc", "/share/", "/plan", "/")) {
      assertThat(cached.matcher(path).find()).as(path).isFalse();
    }
    assertThat(cached.matcher("/css/app.css").find()).isTrue();
  }

  @Test
  void everyFileTheStartingPageNeedsIsKeptWhenTheWorkerIsInstalled() throws Exception {
    String worker = mvc.perform(get("/sw.js")).andReturn().getResponse().getContentAsString();
    String page = mvc.perform(get("/starting")).andReturn().getResponse().getContentAsString();

    Matcher list = Pattern.compile("STARTING_FILES = \\[([^\\]]+)];").matcher(worker);
    assertThat(list.find()).as("STARTING_FILES in sw.js").isTrue();
    Matcher used = Pattern.compile("(?:href|src)=\"(/[^\"]+)\"").matcher(page);
    List<String> files = new ArrayList<>();
    while (used.find()) {
      files.add(used.group(1));
    }
    // One missing file and the page would ask the sleeping server for it.
    assertThat(files).isNotEmpty().allSatisfy(file -> assertThat(list.group(1)).contains(file));
    for (String file : files) {
      mvc.perform(get(file)).andExpect(status().isOk());
    }
  }

  @Test
  void theStartingPageNeverReplacesAShareLinkOrTheSignInRoundTrip() throws Exception {
    String worker = mvc.perform(get("/sw.js")).andReturn().getResponse().getContentAsString();

    Matcher declaration = Pattern.compile("NEVER_STARTING = /(.+)/;").matcher(worker);
    assertThat(declaration.find()).as("NEVER_STARTING regex in sw.js").isTrue();
    Pattern never = Pattern.compile(declaration.group(1).replace("\\/", "/"));
    for (String path :
        List.of(
            "/share/abc",
            "/oauth2/authorization/google",
            "/login/oauth2/code/google",
            "/actuator/health",
            "/starting")) {
      assertThat(never.matcher(path).find()).as(path).isTrue();
    }
    for (String path : List.of("/", "/login", "/plan", "/plan/share", "/meals/7", "/shared")) {
      assertThat(never.matcher(path).find()).as(path).isFalse();
    }
  }

  @Test
  void installHintScriptIsServed() throws Exception {
    mvc.perform(get("/js/install-hint.js")).andExpect(status().isOk());
  }

  @Test
  void servesTheFontsTheStylesheetLoads() throws Exception {
    for (String path :
        List.of(
            "/fonts/baloo2-latin.woff2",
            "/fonts/nunito-latin.woff2",
            "/fonts/nunito-latin-ext.woff2")) {
      mvc.perform(get(path))
          .andExpect(status().isOk())
          .andExpect(content().contentType("font/woff2"));
    }
  }

  @Test
  void servesTheVendoredScriptsAndTheIconForIos() throws Exception {
    for (String path :
        List.of(
            "/js/htmx.min.js",
            "/js/alpine-csp.min.js",
            "/js/app.js",
            "/js/sw-register.js",
            "/icons/apple-touch-icon.png",
            "/icons/favicon.svg",
            "/favicon.ico")) {
      mvc.perform(get(path)).andExpect(status().isOk());
    }
  }
}
