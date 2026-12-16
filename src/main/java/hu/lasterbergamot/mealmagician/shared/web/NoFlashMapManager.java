package hu.lasterbergamot.mealmagician.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;

/**
 * Switches off Spring MVC's flash attributes (values that survive one redirect), which this app
 * does not use.
 *
 * <p>Why it matters: Spring's default keeps them in the session and therefore opens the session on
 * <em>every</em> request, also for a font or a style sheet. Our sessions are rows in the database
 * (PLAN.md D7), so that cost a read and a write per file, and it could undo a sign-in: signing in
 * gives the session a new id, and a file request that had started just before wrote the old id
 * back, so the person landed on the login page again (#212). With this class, and {@code
 * spring.mvc.publish-request-handled-events=false} for the other place in Spring that did the same,
 * only code that really needs the session opens it.
 *
 * <p>{@link DispatcherServlet} finds the bean by its name, so the name must not change.
 */
@Component(DispatcherServlet.FLASH_MAP_MANAGER_BEAN_NAME)
class NoFlashMapManager implements FlashMapManager {

  /**
   * Finds nothing, and does not look in the session either.
   *
   * @param request the current request
   * @param response the current response
   * @return always {@code null}, which means "no flash attributes"
   */
  @Override
  public FlashMap retrieveAndUpdate(HttpServletRequest request, HttpServletResponse response) {
    return null;
  }

  /**
   * Refuses to store flash attributes, so that a developer who adds some notices at once instead of
   * wondering where they went. An empty map is fine: MockMvc hands one over for every request.
   *
   * @param flashMap the attributes a controller added
   * @param request the current request
   * @param response the current response
   * @throws UnsupportedOperationException if there is something to store
   */
  @Override
  public void saveOutputFlashMap(
      FlashMap flashMap, HttpServletRequest request, HttpServletResponse response) {
    if (!flashMap.isEmpty()) {
      throw new UnsupportedOperationException(
          "Flash attributes are switched off, see NoFlashMapManager");
    }
  }
}
