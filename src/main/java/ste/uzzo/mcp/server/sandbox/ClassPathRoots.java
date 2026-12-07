package ste.uzzo.mcp.server.sandbox;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * Where the JVM reads class and jar files from: the JDK, the class path (with the entries
 * that jars name in their manifest {@code Class-Path}, as the JVM expands them) and the
 * module path. Class loading goes through these files also when a tool is on the stack, so
 * they are the only {@code .class} and {@code .jar} files a tool may cause to be read
 * without a grant (sandbox/US-000024).
 */
final class ClassPathRoots {

    private final List<Path> roots;

    private ClassPathRoots(List<Path> roots) {
        this.roots = List.copyOf(roots);
    }

    /** Computed once, before the manager is installed. */
    static ClassPathRoots ofThisJvm() {
        Set<Path> found = new HashSet<>();
        add(found, System.getProperty("java.home"));
        for (String property : new String[] {"java.class.path", "surefire.real.class.path", "jdk.module.path"}) {
            String value = System.getProperty(property);
            if (value != null) {
                for (String entry : value.split(File.pathSeparator)) {
                    addWithManifestEntries(found, entry);
                }
            }
        }
        try { // every jar of the class path has a manifest
            Enumeration<URL> manifests = ClassPathRoots.class.getClassLoader().getResources("META-INF/MANIFEST.MF");
            while (manifests.hasMoreElements()) {
                String url = manifests.nextElement().toString();
                if (url.startsWith("jar:file:") && url.contains("!/")) {
                    add(found, Path.of(URI.create(url.substring("jar:".length(), url.indexOf("!/")))).toString());
                }
            }
        } catch (IOException | RuntimeException e) {
            // the class path property is enough in the usual cases
        }
        return new ClassPathRoots(new ArrayList<>(found));
    }

    static ClassPathRoots of(List<Path> roots) {
        return new ClassPathRoots(roots);
    }

    boolean contains(Path file) {
        for (Path root : roots) {
            if (file.startsWith(root)) {
                return true;
            }
        }
        return false;
    }

    private static void addWithManifestEntries(Set<Path> found, String entry) {
        if (entry.isBlank()) {
            return;
        }
        Path path = add(found, entry);
        if (path == null || !entry.endsWith(".jar") || !Files.isRegularFile(path)) {
            return;
        }
        try (JarFile jar = new JarFile(path.toFile())) {
            Manifest manifest = jar.getManifest();
            String classPath = manifest == null ? null : manifest.getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
            if (classPath != null) {
                for (String name : classPath.trim().split("\\s+")) {
                    addManifestEntry(found, path.getParent(), name);
                }
            }
        } catch (IOException | RuntimeException e) {
            // a jar that cannot be read is not a class path entry the JVM can use either
        }
    }

    private static void addManifestEntry(Set<Path> found, Path base, String name) {
        try {
            Path resolved = name.startsWith("file:") ? Path.of(URI.create(name)) : base.resolve(name);
            add(found, resolved.toString());
        } catch (RuntimeException e) {
            // an entry that is not a file path is not read from the file system
        }
    }

    private static Path add(Set<Path> found, String entry) {
        if (entry == null || entry.isBlank()) {
            return null;
        }
        Path path = Path.of(entry).toAbsolutePath().normalize();
        found.add(path);
        return path;
    }
}
