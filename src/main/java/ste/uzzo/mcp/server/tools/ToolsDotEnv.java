package ste.uzzo.mcp.server.tools;

import java.util.Optional;

import ste.lazyjava.dotenv.DefaultDotEnv;

/**
 * The configuration the tools can read (tools/US-000028): the sources of {@link DefaultDotEnv}
 * restricted to the names under the prefix {@code uzzo.tools}. A tool asks for {@code api_key};
 * the server looks up {@code uzzo.tools.api_key}, so a tool cannot reach anything outside the prefix.
 * Session-specific server values are overlaid by {@link SessionTools}.
 * <p>
 * It is created once, at startup, when no tool is on the stack: the sources are read with the
 * permissions of the server and {@link #get} needs none.
 */
public final class ToolsDotEnv extends DefaultDotEnv {

    static final String PREFIX = "uzzo.tools.";

    public ToolsDotEnv() {
        super(name -> name.startsWith(PREFIX));
    }

    @Override
    public Optional<String> get(String name) {
        return name == null ? Optional.empty() : super.get(PREFIX + name);
    }
}
