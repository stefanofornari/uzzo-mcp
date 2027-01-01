package ste.uzzo.mcp.server.sandbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import ste.lloop.Loop;

/**
 * What the administrator approved for each tool in {@code config/tool-grants.json}
 * (sandbox/US-000039): per tool ({@code <jar>!<class>}), per resource type, the names it may
 * read ({@code r}) or read and write ({@code rw}, which includes read). The resource {@code jvm}
 * lists the JVM-wide operations the tool may execute ({@code e}), such as {@code shutdownHooks}, {@code setContextClassLoader},
 * {@code accessDeclaredMembers}, {@code modifyThread} and {@code enableContextClassLoaderOverride} (sandbox/US-000042, indexer/US-000048, sandbox/US-000057). The resource {@code fs} lists files and directories the tool may read
 * ({@code r}) or read and write ({@code rw}): a name with a trailing {@code /} is a directory, covering
 * everything under it, otherwise it is exactly that file; a name is an absolute path or starts with
 * {@code ~/}, which is replaced by the home directory when the file is read (sandbox/US-000043).
 * <p>
 * The file is JSON with line and block comments, read once at startup. Names are exact,
 * each listed once per resource. A file that cannot be trusted is refused with a
 * {@link ToolGrantsException}; a missing file means no grants.
 */
public final class ToolGrants {

    /** The resource types the file may grant. */
    public static final Set<String> RESOURCES = Set.of("varenv", "sysprops", "jvm", "fs");

    /** The resource whose names are operations, granted with the mode {@code e}. */
    public static final String JVM = "jvm";

    /** The {@code jvm} operation that, with the session grant {@code process:e:mvn}, lets a tool start Maven (sandbox/US-000054). */
    public static final String PROCESSES = "processes";

    /** The resource whose names are files (no trailing {@code /}) and directories (trailing {@code /}). */
    public static final String FS = "fs";

    /** The operations the resource {@code jvm} may list. */
    public static final Set<String> JVM_OPERATIONS = Set.of(
        "shutdownHooks", "setContextClassLoader", "accessDeclaredMembers", "modifyThread", "enableContextClassLoaderOverride",
        ToolGrants.PROCESSES);

    /** No grants at all. */
    public static final ToolGrants NONE = new ToolGrants(Map.of());

    private static final JsonMapper MAPPER = JsonMapper.builder()
        .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .build();

    /** A listed file or directory, resolved like the paths a tool uses are (links followed). */
    private record Listed(Path path, boolean directory) {

        boolean covers(Path canonicalTarget) {
            return directory ? canonicalTarget.startsWith(path) : canonicalTarget.equals(path);
        }
    }

    private record Names(Set<String> read, Set<String> write, Set<String> execute,
                         List<Listed> readPaths, List<Listed> writePaths) {
    }

    /** tool -> resource -> names */
    private final Map<String, Map<String, Names>> grants;

    private final boolean listsPaths;

    private ToolGrants(Map<String, Map<String, Names>> grants) {
        this.grants = grants;
        this.listsPaths = grants.values().stream().map(resources -> resources.get(FS))
            .anyMatch(names -> names != null && !(names.readPaths().isEmpty() && names.writePaths().isEmpty()));
    }

    /**
     * @return the grants of the file, or {@link #NONE} when it does not exist
     * @throws ToolGrantsException when the file cannot be trusted
     */
    public static ToolGrants load(Path file) {
        String home = System.getProperty("user.home");
        return load(file, home == null || home.isBlank() ? null : Path.of(home));
    }

    /**
     * @param home the directory that a leading {@code ~/} stands for; {@code null} when there is none
     * @return the grants of the file, or {@link #NONE} when it does not exist
     * @throws ToolGrantsException when the file cannot be trusted
     */
    static ToolGrants load(Path file, Path home) {
        if (!Files.isRegularFile(file)) {
            return NONE;
        }
        try {
            return parse(file, Files.readString(file), home == null ? null : home.toAbsolutePath().normalize());
        } catch (IOException e) {
            throw new ToolGrantsException(file, e.toString(), e);
        }
    }

    /** Loads and initialises what a check uses, before the security manager is installed. */
    static void preload() {
        Path home = Path.of("").toAbsolutePath();
        ToolGrants preloaded = parse(Path.of("tool-grants.json"), "{\"a.jar!B\": {\"varenv\": {\"r\": [\"X\"]}, \"sysprops\": {\"rw\": [\"y\"]},"
            + " \"jvm\": {\"e\": [\"shutdownHooks\"]}, \"fs\": {\"r\": [\"~/x\"], \"rw\": [\"~/y/\"]}}}", home);
        preloaded.mayExecute("a.jar!B", "jvm", "shutdownHooks");
        preloaded.mayAccessPath("a.jar!B", home.resolve("y/z"), true);
    }

    private static ToolGrants parse(Path file, String content, Path home) {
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
        Loop.on(root.properties()).loop(tool -> {
            grants.put(tool.getKey(), tool(file, tool.getKey(), tool.getValue(), home));
        });
        return new ToolGrants(grants);
    }

    private static Map<String, Names> tool(Path file, String tool, JsonNode node, Path home) {
        int bang = tool.indexOf('!');
        if (bang <= 0 || bang == tool.length() - 1) {
            throw new ToolGrantsException(file, "'" + tool + "' is not a tool, expected <jar>!<class>");
        }
        if (!node.isObject()) {
            throw new ToolGrantsException(file, "the entry of '" + tool + "' must be an object keyed by resource type");
        }
        Map<String, Names> resources = new LinkedHashMap<>();
        Loop.on(node.properties()).loop(resource -> {
            String where = "'" + tool + "' / '" + resource.getKey() + "'";
            if (!RESOURCES.contains(resource.getKey())) {
                throw new ToolGrantsException(file, "unknown resource type in " + where + ", expected one of " + new TreeSet<>(RESOURCES));
            }
            resources.put(resource.getKey(), names(file, where, resource.getKey(), resource.getValue(), home));
        });
        return resources;
    }

    private static Names names(Path file, String where, String resource, JsonNode node, Path home) {
        boolean jvm = JVM.equals(resource);
        boolean fs = FS.equals(resource);
        String modes = jvm ? "e" : "r or rw";
        if (!node.isObject()) {
            throw new ToolGrantsException(file, where + " must be an object keyed by mode, " + modes);
        }
        Set<String> listed = new HashSet<>();
        Set<String> read = new LinkedHashSet<>();
        Set<String> write = new LinkedHashSet<>();
        Set<String> execute = new LinkedHashSet<>();
        List<Listed> readPaths = new ArrayList<>();
        List<Listed> writePaths = new ArrayList<>();
        Loop.on(node.properties()).loop(mode -> {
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
            Loop.on(mode.getValue()).loop(name -> {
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
                Parsed path = fs ? path(file, where, value, home) : null;
                String entry = path == null ? value : path.key();
                if (!listed.add(entry)) {
                    throw new ToolGrantsException(file, "'" + value + "' is listed more than once in " + where
                        + (path == null ? "" : " (as " + entry + ")"));
                }
                target.add(entry);
                if (path != null) {
                    ("r".equals(key) ? readPaths : writePaths).add(path.resolved());
                }
            });
        });
        return new Names(Set.copyOf(read), Set.copyOf(write), Set.copyOf(execute), List.copyOf(readPaths), List.copyOf(writePaths));
    }

    /** What a name of {@code fs} stands for: its absolute form, which identifies the entry, and the path with links resolved. */
    private record Parsed(String key, Listed resolved) {
    }

    /**
     * The file or directory a name of {@code fs} lists: an absolute path or one that starts with
     * {@code ~/}, with no {@code ..}; a trailing {@code /} makes it a directory. Links are resolved
     * now, like the paths that a tool uses are when they are checked.
     */
    private static Parsed path(Path file, String where, String name, Path home) {
        String problem = "'" + name + "' in " + where;
        if (name.indexOf('~') > 0 || (name.startsWith("~") && !name.startsWith("~/"))) {
            throw new ToolGrantsException(file, problem + ": a ~ is accepted only as the start of ~/, the home directory");
        }
        String absolute = name;
        if (name.startsWith("~/")) {
            if (home == null) {
                throw new ToolGrantsException(file, problem + ": the home directory is not known (user.home is not set), so ~ cannot be replaced");
            }
            absolute = home.toString() + "/" + name.substring(2);
        }
        Path path;
        try {
            path = Path.of(absolute);
        } catch (InvalidPathException e) {
            throw new ToolGrantsException(file, problem + ": not a valid path (" + e.getReason() + ")", e);
        }
        if (!path.isAbsolute()) {
            throw new ToolGrantsException(file, problem + ": the path must be absolute or start with ~/");
        }
        for (Path element : path) { // not Loop.on(path): that reads the lines of the file
            if (element.toString().equals("..")) {
                throw new ToolGrantsException(file, problem + ": a .. segment is not accepted");
            }
        }
        boolean directory = name.endsWith("/");
        path = path.normalize();
        return new Parsed(path + (directory ? "/" : ""), new Listed(FileGrant.canonical(path).orElse(path), directory));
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

    /**
     * May the tool read, or with {@code write} read and write, the canonical path? It is, or lies under,
     * a file or directory that {@code fs} lists for the tool; {@code rw} includes read (sandbox/US-000043).
     */
    public boolean mayAccessPath(String tool, Path canonicalTarget, boolean write) {
        Names names = names(tool, FS);
        if (names == null) {
            return false;
        }
        for (Listed listed : names.writePaths()) {
            if (listed.covers(canonicalTarget)) {
                return true;
            }
        }
        if (!write) {
            for (Listed listed : names.readPaths()) {
                if (listed.covers(canonicalTarget)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Does the file list a file or directory for any tool? */
    public boolean listsPaths() {
        return listsPaths;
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
