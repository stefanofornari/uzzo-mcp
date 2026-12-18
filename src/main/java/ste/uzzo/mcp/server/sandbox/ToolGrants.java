package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;

/**
 * What the administrator approved for each tool in {@code config/tool-grants.json}
 * (sandbox/US-000039): per tool ({@code <jar>!<class>}), per resource type, the names it may
 * read ({@code r}) or read and write ({@code rw}, which includes read). The resource {@code jvm}
 * lists the JVM-wide operations the tool may execute ({@code e}), such as {@code shutdownHooks}
 * (sandbox/US-000042).
 * <p>
 * The file is JSON with line and block comments, read once at startup. Names are exact,
 * each listed once per resource. A file that cannot be trusted is refused with a
 * {@link ToolGrantsException}; a missing file means no grants.
 */
public final class ToolGrants {

    /** The resource types the file may grant. */
    public static final Set<String> RESOURCES = Set.of("varenv", "sysprops", "jvm");

    /** The resource whose names are operations, granted with the mode {@code e}. */
    public static final String JVM = "jvm";

    /** The operations the resource {@code jvm} may list. */
    public static final Set<String> JVM_OPERATIONS = Set.of("shutdownHooks");

    /** No grants at all. */
    public static final ToolGrants NONE = new ToolGrants(Map.of());

    private static final JsonMapper MAPPER = JsonMapper.builder()
        .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .build();

    private record Names(Set<String> read, Set<String> write, Set<String> execute) {
    }

    /** tool -> resource -> names */
    private final Map<String, Map<String, Names>> grants;

    private ToolGrants(Map<String, Map<String, Names>> grants) {
        this.grants = grants;
    }

    /**
     * @return the grants of the file, or {@link #NONE} when it does not exist
     * @throws ToolGrantsException when the file cannot be trusted
     */
    public static ToolGrants load(Path file) {
        if (!Files.isRegularFile(file)) {
            return NONE;
        }
        try {
            return parse(file, Files.readString(file));
        } catch (IOException e) {
            throw new ToolGrantsException(file, e.toString(), e);
        }
    }

    /** Loads and initialises what a check uses, before the security manager is installed. */
    static void preload() {
        parse(Path.of("tool-grants.json"), "{\"a.jar!B\": {\"varenv\": {\"r\": [\"X\"]}, \"sysprops\": {\"rw\": [\"y\"]}, \"jvm\": {\"e\": [\"shutdownHooks\"]}}}")
            .mayExecute("a.jar!B", "jvm", "shutdownHooks");
    }

    private static ToolGrants parse(Path file, String content) {
        JsonNode root;
        try {
            root = MAPPER.readTree(content);
        } catch (JsonParseException e) {
            throw new ToolGrantsException(file, e.getOriginalMessage() + " at line "
                + e.getLocation().getLineNr() + ", column " + e.getLocation().getColumnNr(), e);
        } catch (IOException e) {
            throw new ToolGrantsException(file, e.toString(), e);
        }
        if (root == null || root.isMissingNode() || !root.isObject()) {
            throw new ToolGrantsException(file, "the content must be a JSON object keyed by <jar>!<class>");
        }

        Map<String, Map<String, Names>> grants = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> tool : root.properties()) {
            grants.put(tool.getKey(), tool(file, tool.getKey(), tool.getValue()));
        }
        return new ToolGrants(grants);
    }

    private static Map<String, Names> tool(Path file, String tool, JsonNode node) {
        int bang = tool.indexOf('!');
        if (bang <= 0 || bang == tool.length() - 1) {
            throw new ToolGrantsException(file, "'" + tool + "' is not a tool, expected <jar>!<class>");
        }
        if (!node.isObject()) {
            throw new ToolGrantsException(file, "the entry of '" + tool + "' must be an object keyed by resource type");
        }
        Map<String, Names> resources = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> resource : node.properties()) {
            String where = "'" + tool + "' / '" + resource.getKey() + "'";
            if (!RESOURCES.contains(resource.getKey())) {
                throw new ToolGrantsException(file, "unknown resource type in " + where + ", expected one of " + new TreeSet<>(RESOURCES));
            }
            resources.put(resource.getKey(), names(file, where, resource.getKey(), resource.getValue()));
        }
        return resources;
    }

    private static Names names(Path file, String where, String resource, JsonNode node) {
        boolean jvm = JVM.equals(resource);
        String modes = jvm ? "e" : "r or rw";
        if (!node.isObject()) {
            throw new ToolGrantsException(file, where + " must be an object keyed by mode, " + modes);
        }
        Set<String> listed = new HashSet<>();
        Set<String> read = new LinkedHashSet<>();
        Set<String> write = new LinkedHashSet<>();
        Set<String> execute = new LinkedHashSet<>();
        for (Map.Entry<String, JsonNode> mode : node.properties()) {
            String key = mode.getKey();
            Set<String> target = jvm
                ? ("e".equals(key) ? execute : null)
                : ("r".equals(key) ? read : "rw".equals(key) ? write : null);
            if (target == null) {
                throw new ToolGrantsException(file, "unknown mode '" + key + "' in " + where + ", expected " + modes);
            }
            if (!mode.getValue().isArray()) {
                throw new ToolGrantsException(file, "the names of mode '" + mode.getKey() + "' in " + where + " must be a list");
            }
            for (JsonNode name : mode.getValue()) {
                if (!name.isTextual() || name.asText().isBlank()) {
                    throw new ToolGrantsException(file, "a name in " + where + " must be a non-empty string");
                }
                String value = name.asText();
                if (value.contains("*")) {
                    throw new ToolGrantsException(file, "'" + value + "' in " + where + " contains *: names are exact, wildcards are not supported");
                }
                if (jvm && !JVM_OPERATIONS.contains(value)) {
                    throw new ToolGrantsException(file, "unknown operation '" + value + "' in " + where + ", expected one of " + new TreeSet<>(JVM_OPERATIONS));
                }
                if (!listed.add(value)) {
                    throw new ToolGrantsException(file, "'" + value + "' is listed more than once in " + where);
                }
                target.add(value);
            }
        }
        return new Names(Set.copyOf(read), Set.copyOf(write), Set.copyOf(execute));
    }

    /** May the tool read the name of the resource? {@code rw} includes read. */
    public boolean mayRead(String tool, String resource, String name) {
        Names names = names(tool, resource);
        return names != null && (names.read().contains(name) || names.write().contains(name));
    }

    /** May the tool write the name of the resource? */
    public boolean mayWrite(String tool, String resource, String name) {
        Names names = names(tool, resource);
        return names != null && names.write().contains(name);
    }

    /** May the tool execute the operation of the resource {@code jvm}? */
    public boolean mayExecute(String tool, String resource, String name) {
        Names names = names(tool, resource);
        return names != null && names.execute().contains(name);
    }

    /** The tools the file has an entry for. */
    public Set<String> tools() {
        return Set.copyOf(grants.keySet());
    }

    private Names names(String tool, String resource) {
        Map<String, Names> resources = grants.get(tool);
        return resources == null ? null : resources.get(resource);
    }
}
