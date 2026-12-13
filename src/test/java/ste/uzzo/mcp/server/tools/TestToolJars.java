package ste.uzzo.mcp.server.tools;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import dev.langchain4j.agent.tool.Tool;

/**
 * Builds small tool jars for tests, by compiling the given source at test time.
 * <p>
 * The classes live only in the jar (never on the test classpath), so they are loaded
 * from the jar exactly as the server does it.
 */
public final class TestToolJars {

    private TestToolJars() {
    }

    /**
     * Compiles {@code source} (a class in the default package named {@code className})
     * and packs it in {@code directory/jarName}.
     */
    public static Path create(Path directory, String jarName, String className, String source) throws IOException {
        return create(directory, jarName, java.util.Map.of(className, source));
    }

    /** Compiles several classes of the default package (class name to source) into one jar. */
    public static Path create(Path directory, String jarName, java.util.Map<String, String> sources) throws IOException {
        Path work = Files.createTempDirectory(directory, "build-");
        java.util.List<String> sourceFiles = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> source : sources.entrySet()) {
            Path sourceFile = work.resolve(source.getKey() + ".java");
            Files.writeString(sourceFile, source.getValue());
            sourceFiles.add(sourceFile.toString());
        }
        String className = String.join(",", sources.keySet());

        Path classes = Files.createDirectory(work.resolve("classes"));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        java.util.List<String> arguments = new java.util.ArrayList<>(java.util.List.of(
            "-cp", String.join(java.io.File.pathSeparator,
                locationOf(Tool.class),
                locationOf(ste.uzzo.mcp.server.sandbox.ContextProbe.class), // test classes a tool may call
                locationOf(ste.uzzo.mcp.server.sandbox.CallContext.class),
                locationOf(ste.lazyjava.dotenv.DotEnv.class)), // what a tool may be given (tools/US-000028)
            "-parameters",
            "-d", classes.toString()));
        arguments.addAll(sourceFiles);
        int result = compiler.run(null, null, null, arguments.toArray(String[]::new));
        if (result != 0) {
            throw new IOException("Cannot compile test tool " + className);
        }

        Path jar = directory.resolve(jarName);
        try (OutputStream out = Files.newOutputStream(jar); JarOutputStream jarOut = new JarOutputStream(out)) {
            try (Stream<Path> files = Files.walk(classes)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    jarOut.putNextEntry(new JarEntry(classes.relativize(file).toString().replace('\\', '/')));
                    Files.copy(file, jarOut);
                    jarOut.closeEntry();
                }
            }
        }
        return jar;
    }

    /** A tool class with one parameterless tool named {@code Echo}. */
    public static final String ECHO_SOURCE = """
        import dev.langchain4j.agent.tool.Tool;
        public class EchoTool {
            @Tool(name = "Echo", value = "Says hello")
            public String echo() { return "hello from the jar"; }
        }
        """;

    private static String locationOf(Class<?> type) {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
