package hu.lasterbergamot.mealmagician.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.shared.i18n.I18nConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The "starting up" page (#212) is the one page a browser keeps, so it must hold nothing about
 * anybody. Run with the real security configuration.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class StartingPageTests {

  @Autowired private MockMvc mvc;

  @Test
  void anybodyMayFetchItAndItStartsNoSessionAndSetsNoCookie() throws Exception {
    MvcResult result = mvc.perform(get("/starting")).andExpect(status().isOk()).andReturn();

    assertThat(result.getRequest().getSession(false)).isNull();
    assertThat(result.getResponse().getHeaders("Set-Cookie")).isEmpty();
    assertThat(result.getResponse().getContentAsString()).doesNotContain("_csrf");
  }

  @Test
  void itHoldsBothLanguagesAndIsTheSameWhateverTheVisitorChose() throws Exception {
    String plain = body(new Cookie("unrelated", "x"));

    assertThat(plain).contains("Ébredezik az alkalmazás").contains("Waking up");
    assertThat(body(new Cookie(I18nConfig.COOKIE_NAME, "en"))).isEqualTo(plain);
    assertThat(body(new Cookie("mm_theme", "dark"))).isEqualTo(plain);
  }

  private String body(Cookie cookie) throws Exception {
    return mvc.perform(get("/starting").cookie(cookie))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
