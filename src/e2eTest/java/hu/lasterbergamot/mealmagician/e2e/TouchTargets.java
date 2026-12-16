package hu.lasterbergamot.mealmagician.e2e;

/** The smallest size of anything people press, shared by the browser tests. */
final class TouchTargets {

  /**
   * The design asks for 44 px. The browser measures in fractions and can report 43.99994 for a
   * control that is 44 px tall, so the tests allow a tenth of a pixel for rounding.
   */
  static final double MIN_PX = 43.9;

  private TouchTargets() {}
}
