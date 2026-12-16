package hu.lasterbergamot.mealmagician.assistant.internal;

import static org.assertj.core.api.Assertions.assertThat;

import hu.lasterbergamot.mealmagician.assistant.ChatTurn;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class ChatSessionTest {

  private static final long HOME = 1L;
  private static final long OTHER = 2L;

  @Test
  void aNewSessionHasNoConversation() {
    assertThat(ChatSession.read(new MockHttpSession(), HOME)).isEmpty();
  }

  @Test
  void aValueOfAnotherTypeUnderTheAttributeIsNoConversation() {
    var session = new MockHttpSession();
    session.setAttribute(ChatSession.attribute(HOME), "not a list");

    assertThat(ChatSession.read(session, HOME)).isEmpty();
  }

  @Test
  void foreignItemsInTheListAreSkipped() {
    var session = new MockHttpSession();
    List<Object> mixed = new ArrayList<>();
    mixed.add("stray");
    mixed.add(ChatTurn.user("kept"));
    session.setAttribute(ChatSession.attribute(HOME), mixed);

    assertThat(ChatSession.read(session, HOME)).containsExactly(ChatTurn.user("kept"));
  }

  @Test
  void aQuestionAndItsAnswerAreAppendedInOrder() {
    var session = new MockHttpSession();

    ChatSession.append(session, HOME, ChatTurn.user("egy"), ChatTurn.assistant("kettő"));

    assertThat(ChatSession.read(session, HOME))
        .containsExactly(ChatTurn.user("egy"), ChatTurn.assistant("kettő"));
  }

  @Test
  void theConversationKeepsOnlyTheLastTwentyTurns() {
    var session = new MockHttpSession();
    for (int i = 1; i <= 12; i++) {
      ChatSession.append(session, HOME, ChatTurn.user("q" + i), ChatTurn.assistant("a" + i));
    }

    List<ChatTurn> turns = ChatSession.read(session, HOME);
    assertThat(turns).hasSize(ChatSession.MAX_TURNS);
    assertThat(turns.getFirst()).isEqualTo(ChatTurn.user("q3"));
    assertThat(turns.getLast()).isEqualTo(ChatTurn.assistant("a12"));
  }

  @Test
  void clearingForgetsEverything() {
    var session = new MockHttpSession();
    ChatSession.append(session, HOME, ChatTurn.user("x"), ChatTurn.assistant("y"));

    ChatSession.clear(session, HOME);

    assertThat(ChatSession.read(session, HOME)).isEmpty();
  }

  @Test
  void eachHouseholdHasItsOwnConversation() {
    var session = new MockHttpSession();
    ChatSession.append(session, HOME, ChatTurn.user("home"), ChatTurn.assistant("h"));

    assertThat(ChatSession.read(session, OTHER)).isEmpty();

    ChatSession.append(session, OTHER, ChatTurn.user("other"), ChatTurn.assistant("o"));
    ChatSession.clear(session, HOME);

    assertThat(ChatSession.read(session, HOME)).isEmpty();
    assertThat(ChatSession.read(session, OTHER))
        .containsExactly(ChatTurn.user("other"), ChatTurn.assistant("o"));
  }

  @Test
  void theStoredTurnsAreSerialisable() throws Exception {
    var turns = List.of(ChatTurn.user("ő"), ChatTurn.assistant("ok"));
    var bytes = new java.io.ByteArrayOutputStream();
    try (var out = new java.io.ObjectOutputStream(bytes)) {
      out.writeObject(new ArrayList<>(turns));
    }
    try (var in =
        new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
      assertThat((List<?>) in.readObject()).isEqualTo(turns);
    }
  }
}
