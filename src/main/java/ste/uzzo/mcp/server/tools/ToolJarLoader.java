package ste.uzzo.mcp.server.tools;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import ste.uzzo.mcp.server.indexer.ProjectIndexes;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.uzzo.mcp.server.sandbox.ToolClassLoader;
import ste.lazyjava.safe.Safe;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import ste.lazyjava.dotenv.DotEnv;
import ste.lloop.Loop;

/**
 * Loads tools from the jars of the tools directory.
 * <p>
 * Each jar gets its own {@link ToolClassLoader} whose parent is the server's, so the code
 * source of a tool class is the tool jar, outside the server's own classpath, and the
 * security manager recognises it as tool code. A tool is a method annotated with LangChain4j's {@code @Tool}.
 * A jar that cannot be read, or a class that cannot be loaded, is skipped with a warning.
 */
public final class ToolJarLoader implements Safe {

    private static final Logger LOG = LoggerFactory.getLogger(ToolJarLoader.class);

    private final Path directory;
    private final SessionRegistry sessions;
    private final AgentRegistration agents;
    private final SessionTools sessionTools;
    private final Set<String> toolClasses = new HashSet<>();

    public ToolJarLoader(Path directory) {
        this(directory, null);
    }

    /** The sessions are touched by every call of a tool (sandbox/US-000023); null for none. */
    public ToolJarLoader(Path directory, SessionRegistry sessions) {
        this(directory, sessions, null);
    }

    /**
     * The agents say which agent, if any, a call comes from: its id and name go into the call
     * context (sandbox/US-000034); null for none.
     */
    public ToolJarLoader(Path directory, SessionRegistry sessions, AgentRegistration agents) {
        this(directory, sessions, agents, name -> Optional.empty());
    }

    /**
     * The dotEnv is given to the tool classes that ask for it (tools/US-000028). The instances and
     * class loaders of a session are created at its first call and dropped when it ends or its agent
     * registers again (tools/US-000029).
     */
    public ToolJarLoader(Path directory, SessionRegistry sessions, AgentRegistration agents, DotEnv dotEnv) {
        this(directory, sessions, agents, dotEnv, null);
    }

    /** The indexes give the indexer tools the index of the project of their session (indexer/US-000048); null for none. */
    public ToolJarLoader(Path directory, SessionRegistry sessions, AgentRegistration agents, DotEnv dotEnv,
            ProjectIndexes indexes) {
        this.directory = directory;
        this.sessions = sessions;
        this.agents = agents;
        this.sessionTools = new SessionTools(dotEnv, agents, sessions, indexes);
        safe(sessions, registry -> registry.onEnd(sessionTools::discard));
        safe(agents, registration -> registration.onRegistered(sessionTools::discard));
    }

    /** The tool classes found by {@link #load()}, each as {@code <jar file name>!<class binary name>}. */
    public Set<String> toolClasses() {
        return Set.copyOf(toolClasses);
    }

    /** Scans the tools directory once and returns the tools found. */
    public List<ToolCallback> load() {
        List<ToolCallback> tools = new ArrayList<>();

        if (!Files.isDirectory(directory)) {
            LOG.info("Tools directory {} not found: no tools loaded", directory.toAbsolutePath());
            return tools;
        }

        Set<String> names = new HashSet<>();
        Loop.on(jarsIn(directory)).loop(jar -> {
            try {
                loadJar(jar, tools, names);
            } catch (IOException | RuntimeException e) {
                LOG.warn("Skipping {}: {}", jar.getFileName(), e.toString());
            }
        });

        LOG.info("Loaded {} tool(s) from {}", tools.size(), directory.toAbsolutePath());
        return tools;
    }

    private static List<Path> jarsIn(Path directory) {
        try (Stream<Path> files = Files.list(directory)) {
            return files
                .filter(file -> file.getFileName().toString().endsWith(".jar"))
                .sorted()
                .toList();
        } catch (IOException e) {
            LOG.warn("Cannot read tools directory {}: {}", directory.toAbsolutePath(), e.toString());
            return List.of();
        }
    }

    private void loadJar(Path jar, List<ToolCallback> tools, Set<String> names) throws IOException {
        // only to find the tools: classes are loaded, not initialised, and no instance is made;
        // each session loads the classes again in its own loader (tools/US-000029)
        try (ToolClassLoader loader = new ToolClassLoader(jar.toUri().toURL(), ToolJarLoader.class.getClassLoader());
                JarFile jarFile = new JarFile(jar.toFile())) {
            Loop.on(jarFile.entries()).loop(jarEntry -> {
                String entry = jarEntry.getName();
                if (isClass(entry)) {
                    loadClass(jar, loader, entry, tools, names);
                }
            });
        }
    }

    private static boolean isClass(String entry) {
        return entry.endsWith(".class")
            && !entry.startsWith("META-INF/")
            && !entry.endsWith("module-info.class");
    }

    private void loadClass(Path jar, ClassLoader loader, String entry, List<ToolCallback> tools, Set<String> names) {
        String className = entry.substring(0, entry.length() - ".class".length()).replace('/', '.');

        try {
            Class<?> type = Class.forName(className, false, loader);
            boolean shapeChecked = false;

            for (Method method : type.getDeclaredMethods()) {
                Tool tool = method.getAnnotation(Tool.class);
                if (tool == null) {
                    continue;
                }

                String name = tool.name().isBlank() ? method.getName() : tool.name();
                List<ToolParameter> parameters;
                try {
                    parameters = ToolParameters.describe(method);
                } catch (IllegalArgumentException e) {
                    LOG.debug("Skipping tool {} in {}: {}", name, jar.getFileName(), e.getMessage());
                    continue;
                }
                if (names.contains(name)) {
                    LOG.warn("Skipping tool {} in {}: a tool with this name is already registered", name, jar.getFileName());
                    continue;
                }

                if (!shapeChecked) {
                    // the class loader asks its parent first: such a class would not be tool code
                    if (type.getClassLoader() != loader) {
                        LOG.error("Skipping {} of {}: it is on the server classpath, so it would not be sandboxed",
                            className, jar.getFileName());
                        return;
                    }
                    ToolConstructors.choose(type); // a class the server cannot create is not registered
                    shapeChecked = true;
                }
                names.add(name);
                toolClasses.add(jar.getFileName() + "!" + className);
                ToolSpec spec = new ToolSpec(jar, className, method.getName(), name, descriptionOf(tool, name), parameters);
                tools.add(new JarToolCallback(spec, sessionTools, sessions, agents));
                LOG.info("Registered tool {} from {}", name, jar.getFileName());
            }
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError) {
                throw (VirtualMachineError) e;
            }
            LOG.debug("Skipping class {} of {}: {}", className, jar.getFileName(), e.toString());
        }
    }

    private static String descriptionOf(Tool tool, String name) {
        String description = String.join("\n", tool.value()).trim();
        return description.isEmpty() ? name : description;
    }
}
