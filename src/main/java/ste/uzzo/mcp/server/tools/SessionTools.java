package ste.uzzo.mcp.server.tools;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import ste.uzzo.kb.indexer.embedding.EmbeddingGenerator;
import ste.uzzo.mcp.server.indexer.ProjectIndexes;
import ste.uzzo.mcp.server.sandbox.SessionRegistry;
import ste.uzzo.mcp.server.sandbox.ToolClassLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ste.lazyjava.dotenv.DotEnv;
import ste.lloop.Loop;

/**
 * The tool classes and tool instances of each MCP session (tools/US-000029). Every session gets its
 * own {@link ToolClassLoader} for each tool class, so the statics, pools and threads of a tool never
 * cross sessions or tools, and its own instance of each tool class, created at the first call with the
 * session's {@link DotEnv} and the base directory of the session's agent. They are dropped when the
 * session ends or the agent registers again.
 */
final class SessionTools {

    private static final Logger LOG = LoggerFactory.getLogger(SessionTools.class);

    private static final long INDEX_WAIT_SECONDS = 60;
    private static final String PROJECT_DIRECTORY_KEY = "uzzo.dirs.project";
    private static final String TEMPORARY_DIRECTORY_KEY = "uzzo.dirs.tmp";

    /** The key of calls that come with no MCP session (the tools are then used directly, as in tests). */
    private static final String NO_SESSION = "";

    /** A tool of a session: the instance and its method. */
    record Bound(Object instance, Method method) {
    }

    private static final class State {
        final Map<String, ToolClassLoader> loaders = new HashMap<>();
        final Map<String, Bound> bound = new HashMap<>();
        final Map<String, Object> instances = new HashMap<>(); // one per tool class, shared by its tool methods
    }

    private final DotEnv dotEnv;
    private final AgentRegistration agents;
    private final SessionRegistry sessions;
    private final ProjectIndexes indexes;
    private final Map<String, State> states = new ConcurrentHashMap<>();

    SessionTools(DotEnv dotEnv, AgentRegistration agents, SessionRegistry sessions, ProjectIndexes indexes) {
        this.dotEnv = dotEnv;
        this.agents = agents;
        this.sessions = sessions;
        this.indexes = indexes;
    }

    /**
     * The instance and the method of the tool for the session, created at the first call. Called
     * inside the call context of the session, so what the constructor does is checked as part of it.
     */
    Bound bound(String sessionId, ToolSpec spec) throws ReflectiveOperationException, IOException {
        String key = sessionId == null ? NO_SESSION : sessionId;
        State state = states.computeIfAbsent(key, k -> new State());
        synchronized (state) {
            if (states.get(key) != state) { // discarded while we waited: start again with a new one
                return bound(sessionId, spec);
            }
            String methodKey = spec.className() + "@" + spec.jar() + "#" + spec.methodName()
                + spec.parameters().stream().map(p -> p.javaType().getName()).toList();
            Bound bound = state.bound.get(methodKey);
            if (bound == null) {
                bound = create(sessionId, state, spec);
                state.bound.put(methodKey, bound);
            }
            return bound;
        }
    }

    /** The class of the tool in the session's loader. */
    Class<?> type(String sessionId, ToolSpec spec) throws ReflectiveOperationException, IOException {
        return bound(sessionId, spec).method().getDeclaringClass();
    }

    /** Drops the loaders and instances of the session; the next call creates them again. */
    void discard(String sessionId) {
        State state = states.remove(sessionId == null ? NO_SESSION : sessionId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            state.bound.clear();
            state.instances.clear();
            Loop.on(state.loaders.values()).loop(loader -> {
                try {
                    loader.close();
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Cannot close the class loader of session {}: {}", sessionId, e.toString());
                }
            });
            state.loaders.clear();
        }
    }

    private Bound create(String sessionId, State state, ToolSpec spec) throws ReflectiveOperationException, IOException {
        String key = spec.className() + "@" + spec.jar();
        ToolClassLoader loader = state.loaders.get(key);
        if (loader == null) {
            loader = new ToolClassLoader(spec.jar().toUri().toURL(), spec.className(), SessionTools.class.getClassLoader());
            state.loaders.put(key, loader);
        }
        Class<?> type = Class.forName(spec.className(), true, loader);
        Object instance = state.instances.get(key);
        if (instance == null) {
            instance = instantiate(sessionId, type);
            state.instances.put(key, instance);
        }
        Method method = ToolParameters.method(type, spec.methodName(), spec.parameters());
        method.setAccessible(true);
        return new Bound(instance, method);
    }

    private Object instantiate(String sessionId, Class<?> type) throws ReflectiveOperationException, IOException {
        Constructor<?> constructor = ToolConstructors.choose(type);
        constructor.setAccessible(true);
        Optional<Path> base = agents == null || sessionId == null
            ? Optional.empty()
            : agents.agent(sessionId).map(AgentRegistration.Agent::baseDirectory);
        Optional<Path> temporaryDirectory = sessions == null
            ? Optional.empty()
            : sessions.temporaryDirectory(sessionId);
        DotEnv sessionDotEnv = name -> {
            if (PROJECT_DIRECTORY_KEY.equals(name)) {
                return base.map(Path::toString);
            }
            if (TEMPORARY_DIRECTORY_KEY.equals(name)) {
                return temporaryDirectory.map(Path::toString);
            }
            return dotEnv.get(name);
        };
        ProjectIndexes.Project project = null;
        EmbeddingGenerator embeddings = null;
        if (ToolConstructors.needsIndex(constructor)) {
            project = indexOf(base);
            embeddings = indexes.embeddings(); // loaded here, by the server, not by tool code
        }
        return constructor.newInstance(ToolConstructors.arguments(constructor, sessionDotEnv, base.orElse(null), project, embeddings));
    }

    /** The open index of the project of the session; the tool is told to register first if there is none. */
    private ProjectIndexes.Project indexOf(Optional<Path> base) {
        if (base.isEmpty() || indexes == null) {
            throw new IllegalStateException("This tool works on the index of your project: register the agent with its project first");
        }
        ProjectIndexes.Project project = indexes.current(base.get());
        try {
            return project.opened().get(INDEX_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the index of the project", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException(project.unavailable().orElse("The index of this project is not available yet: try again shortly"), e);
        }
    }
}
