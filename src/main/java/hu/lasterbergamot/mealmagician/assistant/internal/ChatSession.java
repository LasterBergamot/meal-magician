package hu.lasterbergamot.mealmagician.assistant.internal;

import hu.lasterbergamot.mealmagician.assistant.ChatTurn;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;

/**
 * The chat's history in the signed-in session (#161), one conversation per household. It is never
 * written to a table, so it lives as long as the session does: "New conversation" clears the
 * current household's one, and a sign-out or an expired session drops them all.
 *
 * <p>The history is sent to the model again with every question and can hold a household's meals,
 * ratings and recipe text. So each household has its own session attribute, and every method takes
 * the household: a person in two households must never carry one's data into the other (#240).
 *
 * <p>The list is bounded: only the last {@link #MAX_TURNS} messages are kept, so the prompt and the
 * session both stay small. A new list is stored on every change, because the session store only
 * saves an attribute when it is set again.
 */
final class ChatSession {

  /** The start of the session attribute's name; the household's id follows it. */
  private static final String ATTRIBUTE_PREFIX = "mm.assistant.chat.";

  /** How many turns (member messages and answers together) a conversation keeps. */
  static final int MAX_TURNS = 20;

  private ChatSession() {}

  /**
   * The name of the session attribute that holds one household's conversation.
   *
   * @param householdId the household
   * @return the attribute name
   */
  static String attribute(long householdId) {
    return ATTRIBUTE_PREFIX + householdId;
  }

  /**
   * The household's turns stored so far, oldest first. A value of another type under the attribute
   * (which only a bug or a tampered store could produce) is treated as no history rather than as an
   * error.
   *
   * @param session the signed-in session
   * @param householdId the household of the request
   * @return an unmodifiable copy; empty for a new conversation
   */
  static List<ChatTurn> read(HttpSession session, long householdId) {
    Object stored = session.getAttribute(attribute(householdId));
    if (stored instanceof List<?> turns) {
      return turns.stream().filter(ChatTurn.class::isInstance).map(ChatTurn.class::cast).toList();
    }
    return List.of();
  }

  /**
   * Adds a question and its answer to the end of the household's conversation, dropping the oldest
   * turns when the conversation is longer than {@link #MAX_TURNS}.
   *
   * @param session the signed-in session
   * @param householdId the household of the request
   * @param question the member's message
   * @param answer the wizard's answer
   */
  static void append(HttpSession session, long householdId, ChatTurn question, ChatTurn answer) {
    List<ChatTurn> turns = new ArrayList<>(read(session, householdId));
    turns.add(question);
    turns.add(answer);
    while (turns.size() > MAX_TURNS) {
      turns.removeFirst();
    }
    session.setAttribute(attribute(householdId), turns);
  }

  /**
   * Forgets the household's conversation ("New conversation"); the person's other households keep
   * theirs.
   *
   * @param session the signed-in session
   * @param householdId the household of the request
   */
  static void clear(HttpSession session, long householdId) {
    session.removeAttribute(attribute(householdId));
  }
}
