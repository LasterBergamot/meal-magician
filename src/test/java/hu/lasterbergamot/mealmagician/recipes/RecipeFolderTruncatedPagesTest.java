package hu.lasterbergamot.mealmagician.recipes;

import static hu.lasterbergamot.mealmagician.household.HouseholdTestSupport.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.lasterbergamot.mealmagician.household.HouseholdService;
import hu.lasterbergamot.mealmagician.household.HouseholdTestSupport;
import hu.lasterbergamot.mealmagician.recipes.internal.FakeDriveGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The folder card of a list cut at its limit (#202): it warns that not every file is listed. The
 * limit is lowered to two files, so the fake folder is cut.
 */
@SpringBootTest(properties = "mm.recipes.max-files=2")
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "fake-drive"})
class RecipeFolderTruncatedPagesTest {

  @Autowired private MockMvc mvc;
  @Autowired private RecipeService recipes;
  @Autowired private HouseholdService households;
  @Autowired private JdbcTemplate jdbc;

  @AfterEach
  void forgetTheFolders() {
    jdbc.update("delete from recipe_folder");
  }

  @Test
  void aCutListWarnsOnTheCard() throws Exception {
    long user = HouseholdTestSupport.insertUser(jdbc, "folder-cut");
    long household = households.create(user, "Cut folder").id();
    recipes.connect(user, "cut-folder@example.com", household, FakeDriveGateway.ALPHA);

    String html =
        mvc.perform(get("/recipes/folder").with(signedInAs(user)).header("HX-Request", "true"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).contains("Nem minden fájl látszik").contains("Fájlok száma: 2");
  }
}
