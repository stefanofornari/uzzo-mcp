package ste.uzzo.mcp.server.tools;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;

/** The configuration a tool can read: only the names under uzzo.tools (tools/US-000028). */
class ToolsDotEnvTest {

    @AfterEach
    void clean() {
        System.clearProperty("uzzo.tools.api_key");
    }

    @Test
    void a_tool_reads_what_is_under_the_prefix() {
        System.setProperty("uzzo.tools.api_key", "abc");

        then(new ToolsDotEnv().get("api_key")).contains("abc");
    }

    @Test
    void an_unknown_name_has_no_value_or_its_default() {
        ToolsDotEnv env = new ToolsDotEnv();

        then(env.get("nothing_like_this")).isEmpty();
        then(env.get("nothing_like_this", "fallback")).isEqualTo("fallback");
    }

    @Test
    void a_tool_cannot_get_out_of_the_prefix() {
        System.setProperty("outside", "secret");
        try {
            ToolsDotEnv env = new ToolsDotEnv();

            then(env.get("outside")).isEmpty();
            then(env.get("java.version")).isEmpty();
            then(env.get("PATH")).isEmpty();
            then(env.get(null)).isEmpty();
        } finally {
            System.clearProperty("outside");
        }
    }
}
