package hu.lasterbergamot.mealmagician.assistant.internal;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * With the recipes feature on, the assistant's pages say that file names of the recipe folder may
 * go to Google Gemini too (#229). With it off they say only the old sentence; the other page tests
 * check that.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-ai", "fake-drive"})
@Transactional
class AssistantRecipesNoticeTest {

  private static final String FILE_NAMES = "A receptmappában lévő fájlok nevét is láthatja.";

  @Autowired private MockMvc mvc;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void theRequestFormAndTheChatPageNameTheRecipeFiles() throws Exception {
    long anna = HouseholdTestSupport.insertUser(jdbc, "notice-anna");
    households.create(anna, "Annas");

    for (String page : new String[] {"/assistant/week?week=2020-W20", "/assistant"}) {
      mvc.perform(get(page).with(signedInAs(anna)).header("HX-Request", "true"))
          .andExpect(status().isOk())
          .andExpect(content().string(containsString("Google Gemini dolgozza fel.")))
          .andExpect(content().string(containsString(FILE_NAMES)));
    }
  }
}
