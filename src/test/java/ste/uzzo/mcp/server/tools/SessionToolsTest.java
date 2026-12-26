package ste.uzzo.mcp.server.tools;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ste.uzzo.mcp.server.approval.Decisions;
import ste.uzzo.mcp.server.sandbox.GrantStore;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.lazyjava.dotenv.DotEnv;

import static org.assertj.core.api.BDDAssertions.then;
import static org.assertj.core.api.BDDAssertions.thenThrownBy;

/** Every session has its own class loader and instance of each tool, made with the base directory (tools/US-000029). */
class SessionToolsTest {

    private static final String ID_A = "7a84b3ea-eddb-11f1-ae82-976b6c1f3868";
    private static final String ID_B = "7a84b3ea-eddb-11f1-ae82-976b6c1f3869";

    @TempDir
    Path tools;

    private final SessionRegistry sessions = new SessionRegistry(Clock.systemUTC(), Duration.ofMinutes(30));
    private final AgentRegistration registration =
        new AgentRegistration(request -> Decisions.denied(request), new GrantStore(Clock.systemUTC(), sessions), sessions);
    private final DotEnv dotEnv = name -> java.util.Optional.of("value of " + name);
    private final SessionTools sessionTools = new SessionTools(dotEnv, registration, sessions, null);

    SessionToolsTest() {
        sessions.onEnd(sessionTools::discard);
        registration.onRegistered(sessionTools::discard);
    }

    private ToolSpec tool(String className, String source, String method) throws Exception {
        Path jar = TestToolJars.create(tools, className + ".jar", className, source);
        return new ToolSpec(jar, className, method, className, className, List.of());
    }

    private Object call(String session, ToolSpec spec) throws Exception {
        sessions.touch(session);
        SessionTools.Bound bound = sessionTools.bound(session, spec);
        return bound.method().invoke(bound.instance());
    }

    private static final String COUNTER = "public class Counter { static int shared; int own; "
        + "public String next() { shared++; own++; return own + \"/\" + shared; } }";

    @Test
    void each_session_has_its_own_instance_and_its_own_statics() throws Exception {
        ToolSpec counter = tool("Counter", COUNTER, "next");

        then(call("S1", counter)).isEqualTo("1/1");
        then(call("S1", counter)).isEqualTo("2/2");
        then(call("S2", counter)).isEqualTo("1/1");
        then(call("S2", counter)).isEqualTo("2/2");
        then(sessionTools.type("S1", counter)).isNotSameAs(sessionTools.type("S2", counter));
    }

    @Test
    void two_tool_methods_of_one_class_each_get_their_own_method_and_share_the_instance() throws Exception {
        ToolSpec first = tool("Pair", "public class Pair { int calls; public String first() { return \"first\" + (++calls); } "
            + "public String second() { return \"second\" + (++calls); } }", "first");
        ToolSpec second = new ToolSpec(first.jar(), first.className(), "second", "second", "second", List.of());

        then(call("S1", first)).isEqualTo("first1");
        then(call("S1", second)).isEqualTo("second2");
    }

    private List<ToolSpec> jar(String jarName, java.util.Map<String, String> sources, String... toolClasses) throws Exception {
        Path jar = TestToolJars.create(tools, jarName, sources);
        return java.util.Arrays.stream(toolClasses)
            .map(type -> new ToolSpec(jar, type, "go", type, type, List.of()))
            .toList();
    }

    private static final java.util.Map<String, String> TWO_TOOLS = java.util.Map.of(
        "Library", "public class Library { static int count; static int next() { return ++count; } public static void touch() {} }",
        "ToolA", "public class ToolA { public String go() { return String.valueOf(Library.next()); } public String again() { return go(); } }",
        "ToolB", "public class ToolB { public String go() { return String.valueOf(Library.next()); } }");

    @Test
    void two_tools_of_one_jar_do_not_share_state() throws Exception {
        List<ToolSpec> specs = jar("two.jar", TWO_TOOLS, "ToolA", "ToolB");

        then(call("S1", specs.get(0))).isEqualTo("1");
        then(call("S1", specs.get(1))).isEqualTo("1");
        then(sessionTools.type("S1", specs.get(0)).getClassLoader()).isNotSameAs(sessionTools.type("S1", specs.get(1)).getClassLoader());
    }

    @Test
    void the_methods_of_one_tool_share_the_instance_and_the_loader() throws Exception {
        ToolSpec go = jar("two.jar", TWO_TOOLS, "ToolA").get(0);
        ToolSpec again = new ToolSpec(go.jar(), go.className(), "again", "again", "again", List.of());

        SessionTools.Bound first = sessionTools.bound("S1", go);
        SessionTools.Bound second = sessionTools.bound("S1", again);

        then(second.instance()).isSameAs(first.instance());
        then(second.method().getDeclaringClass().getClassLoader()).isSameAs(first.method().getDeclaringClass().getClassLoader());
    }

    @Test
    void a_loader_knows_its_tool_as_jar_and_class() throws Exception {
        ToolSpec spec = jar("two.jar", TWO_TOOLS, "ToolA").get(0);

        then(((ste.uzzo.mcp.server.sandbox.ToolClassLoader) sessionTools.type("S1", spec).getClassLoader()).tool())
            .isEqualTo("two.jar!ToolA");
    }

    @Test
    void ending_the_session_closes_the_loader_of_every_tool() throws Exception {
        List<ToolSpec> specs = jar("two.jar", TWO_TOOLS, "ToolA", "ToolB");
        sessions.touch("S1");
        ClassLoader a = sessionTools.type("S1", specs.get(0)).getClassLoader();
        ClassLoader b = sessionTools.type("S1", specs.get(1)).getClassLoader();

        sessions.end("S1");

        // a closed loader no longer reads its jar: the other tool's class, never loaded by it, cannot be found
        thenThrownBy(() -> a.loadClass("ToolB")).isInstanceOf(ClassNotFoundException.class);
        thenThrownBy(() -> b.loadClass("ToolA")).isInstanceOf(ClassNotFoundException.class);
    }

    @Test
    void the_instance_is_created_with_the_base_directory_of_the_agent() throws Exception {
        ToolSpec based = tool("Based", "public class Based { java.nio.file.Path base; "
            + "public Based(java.nio.file.Path base) { this.base = base; } public String where() { return String.valueOf(base); } }", "where");
        registration.register("S1", "A", ID_A, "/work/a", List.of());
        registration.register("S2", "B", ID_B, "/work/b", List.of());

        then(call("S1", based)).isEqualTo("/work/a");
        then(call("S2", based)).isEqualTo("/work/b");
    }

    @Test
    void a_session_that_did_not_register_gets_no_base_directory() throws Exception {
        ToolSpec based = tool("Based", "public class Based { java.nio.file.Path base; "
            + "public Based(java.nio.file.Path base) { this.base = base; } public String where() { return String.valueOf(base); } }", "where");

        then(call("S1", based)).isEqualTo("null");
    }

    @Test
    void both_the_dotenv_and_the_base_directory_in_either_order() throws Exception {
        registration.register("S1", "A", ID_A, "/work/a", List.of());
        ToolSpec first = tool("First", "public class First { String s; public First(ste.lazyjava.dotenv.DotEnv e, java.nio.file.Path b) "
            + "{ s = b + \"|\" + e.get(\"k\", \"-\"); } public String go() { return s; } }", "go");
        ToolSpec second = tool("Second", "public class Second { String s; public Second(java.nio.file.Path b, ste.lazyjava.dotenv.DotEnv e) "
            + "{ s = b + \"|\" + e.get(\"k\", \"-\"); } public String go() { return s; } }", "go");

        then(call("S1", first)).isEqualTo("/work/a|value of k");
        then(call("S1", second)).isEqualTo("/work/a|value of k");
    }

    @Test
    void session_dotenv_exposes_only_the_current_session_project_directory() throws Exception {
        ToolSpec project = tool("Project", "public class Project { String path; "
            + "public Project(ste.lazyjava.dotenv.DotEnv env) { path = env.get(\"uzzo.dirs.project\", \"\"); } "
            + "public String where() { return path; } }", "where");
        registration.register("S1", "A", ID_A, "/work/a", List.of());
        registration.register("S2", "B", ID_B, "/work/b", List.of());

        then(call("S1", project)).isEqualTo("/work/a");
        then(call("S2", project)).isEqualTo("/work/b");
        then(call("S3", project)).isEqualTo("");

        registration.register("S1", "A", ID_A, "/work/c", List.of());

        then(call("S1", project)).isEqualTo("/work/c");
        then(call("S2", project)).isEqualTo("/work/b");
    }

    @Test
    void session_dotenv_exposes_a_distinct_temporary_directory_until_session_end() throws Exception {
        ToolSpec temporary = tool("Temporary", "public class Temporary { String path; "
            + "public Temporary(ste.lazyjava.dotenv.DotEnv env) { path = env.get(\"uzzo.dirs.tmp\", \"\"); } "
            + "public String where() { return path; } }", "where");

        then(call(null, temporary)).isEqualTo("");

        Path first = Path.of((String) call("S1", temporary));
        Path second = Path.of((String) call("S2", temporary));

        then(first).isNotEqualTo(second);
        then(first).exists();
        then(second).exists();

        sessions.end("S1");

        then(first).doesNotExist();
        then(second).exists();
    }

    @Test
    void registering_again_creates_the_tool_again_with_the_new_directory() throws Exception {
        ToolSpec based = tool("Based", "public class Based { java.nio.file.Path base; "
            + "public Based(java.nio.file.Path base) { this.base = base; } public String where() { return String.valueOf(base); } }", "where");
        registration.register("S1", "A", ID_A, "/work/a", List.of());
        then(call("S1", based)).isEqualTo("/work/a");
        Object before = sessionTools.bound("S1", based).instance();

        registration.register("S1", "A", ID_A, "/work/c", List.of());

        then(call("S1", based)).isEqualTo("/work/c");
        then(sessionTools.bound("S1", based).instance()).isNotSameAs(before);
    }

    @Test
    void the_instance_is_discarded_when_the_session_ends() throws Exception {
        ToolSpec counter = tool("Counter", COUNTER, "next");
        call("S1", counter);
        call("S1", counter);

        sessions.end("S1");

        then(call("S1", counter)).isEqualTo("1/1");
    }

    @Test
    void a_tool_class_with_a_constructor_the_server_cannot_call_is_refused() throws Exception {
        ToolSpec other = tool("Other", "public class Other { public Other(String s) {} public String x() { return \"\"; } }", "x");

        thenThrownBy(() -> sessionTools.bound("S1", other)).isInstanceOf(NoSuchMethodException.class);
    }

    @Test
    void a_constructor_that_fails_is_reported_and_leaves_nothing_behind() throws Exception {
        ToolSpec fail = tool("Fail", "public class Fail { public Fail() { throw new IllegalStateException(\"boom\"); } public String x() { return \"\"; } }", "x");

        thenThrownBy(() -> sessionTools.bound("S1", fail)).hasRootCauseMessage("boom");
        thenThrownBy(() -> sessionTools.bound("S1", fail)).hasRootCauseMessage("boom"); // not remembered as created
    }
}
