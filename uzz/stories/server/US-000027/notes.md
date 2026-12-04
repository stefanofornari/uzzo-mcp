# Notes — server/US-000027

1. **Swing, not JavaFX.** The server stays on JDK 21: JavaFX 25 needs JDK 23+ and AtlantaFX 3 needs Java 25+. The look is FlatLaf (`runtime` dependency, loaded by reflection); without it the dialog falls back to Nimbus.
2. **Not headless.** Spring Boot defaults `java.awt.headless=true`, so the application is started with `headless(false)`. `GraphicsEnvironment.isHeadless()` does not notice a missing display on its own, so a failure to show (`HeadlessException` or anything else) is also a deny with a WARN.
3. **Swing code is server code**: no tool class is on the stack, so the sandbox lets it run freely.
4. **Untrusted text**: agent name and id go in labels with `html.disable`, so `<html>` in a name is shown literally. Control characters are removed from the name before it is logged.
5. **Order**: a single daemon thread (`uzzo-approval`) shows one request at a time; the registering call waits for the answer, with no time limit for now.
6. No unit tests on the Swing classes (overkill); `ApprovalDemo` (test sources) shows the dialog by hand. The window (`ApprovalDialog`) is only a modal always-on-top `JDialog` around it (close or Escape = deny).
7. The default button is Grant, but the default lifetime is the narrowest ("This call only"): the person has to choose to give more.
