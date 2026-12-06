package com.uzzomcp.server.tools;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.uzzomcp.server.sandbox.ToolClassLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ste.lazyjava.dotenv.DotEnv;

/**
 * The tool classes and tool instances of each MCP session (tools/US-000029). Every session gets its
 * own {@link ToolClassLoader} for each tool jar, so the statics, pools and threads of a tool never
 * cross sessions, and its own instance of each tool class, created at the first call with the
 * {@link DotEnv} of the server and the base directory of the session's agent. They are dropped when
 * the session ends or the agent registers again.
 */
final class SessionTools {

    private static final Logger LOG = LoggerFactory.getLogger(SessionTools.class);

    /** The key of calls that come with no MCP session (the tools are then used directly, as in tests). */
    private static final String NO_SESSION = "";

    /** A tool of a session: the instance and its method. */
    record Bound(Object instance, Method method) {
    }

    private static final class State {
        final Map<Path, ToolClassLoader> loaders = new HashMap<>();
        final Map<String, Bound> bound = new HashMap<>();
    }

    private final DotEnv dotEnv;
    private final AgentRegistration agents;
    private final Map<String, State> states = new ConcurrentHashMap<>();

    SessionTools(DotEnv dotEnv, AgentRegistration agents) {
        this.dotEnv = dotEnv;
        this.agents = agents;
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
            Bound bound = state.bound.get(spec.className() + "@" + spec.jar());
            if (bound == null) {
                bound = create(sessionId, state, spec);
                state.bound.put(spec.className() + "@" + spec.jar(), bound);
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
            for (ToolClassLoader loader : state.loaders.values()) {
                try {
                    loader.close();
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Cannot close the class loader of session {}: {}", sessionId, e.toString());
                }
            }
            state.loaders.clear();
        }
    }

    private Bound create(String sessionId, State state, ToolSpec spec) throws ReflectiveOperationException, IOException {
        ToolClassLoader loader = state.loaders.get(spec.jar());
        if (loader == null) {
            loader = new ToolClassLoader(spec.jar().toUri().toURL(), SessionTools.class.getClassLoader());
            state.loaders.put(spec.jar(), loader);
        }
        Class<?> type = Class.forName(spec.className(), true, loader);
        Constructor<?> constructor = ToolConstructors.choose(type);
        constructor.setAccessible(true);
        Path base = agents == null || sessionId == null ? null : agents.agent(sessionId).map(AgentRegistration.Agent::baseDirectory).orElse(null);
        Object instance = constructor.newInstance(ToolConstructors.arguments(constructor, dotEnv, base));
        Method method = type.getDeclaredMethod(spec.methodName());
        method.setAccessible(true);
        return new Bound(instance, method);
    }
}
