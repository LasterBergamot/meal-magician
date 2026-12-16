package hu.lasterbergamot.mealmagician.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.FlashMap;

/** Flash attributes are off: looking for them opens no session, and adding some fails loudly. */
class NoFlashMapManagerTest {

  private final NoFlashMapManager manager = new NoFlashMapManager();
  private final MockHttpServletRequest request = new MockHttpServletRequest();
  private final MockHttpServletResponse response = new MockHttpServletResponse();

  @Test
  void lookingForFlashAttributesOpensNoSession() {
    assertThat((Object) manager.retrieveAndUpdate(request, response)).isNull();
    assertThat(request.getSession(false)).isNull();
  }

  @Test
  void addingFlashAttributesFailsInsteadOfLosingThem() {
    FlashMap flashMap = new FlashMap();
    manager.saveOutputFlashMap(flashMap, request, response); // Nothing to store is no mistake.

    flashMap.put("message", "Saved");
    assertThatThrownBy(() -> manager.saveOutputFlashMap(flashMap, request, response))
        .isInstanceOf(UnsupportedOperationException.class)
        .hasMessageContaining("NoFlashMapManager");
  }
}
