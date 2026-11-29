package com.uzzomcp.client;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import javax.jmdns.JmDNS;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;

/**
 * The client library needs neither Spring nor the server (discovery/US-000013): its classes
 * load with a class loader that refuses every Spring and server class.
 */
class ClientLibraryIsolationTest {

    @Test
    void client_classes_load_without_spring_and_without_server_classes() throws Exception {
        Path classes = Paths.get(DiscoveredServer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        URL jmdns = JmDNS.class.getProtectionDomain().getCodeSource().getLocation();

        try (URLClassLoader loader = new RestrictedLoader(new URL[] {classes.toUri().toURL(), jmdns})) {
            List<String> names = clientClassNames(classes);

            then(names).contains("com.uzzomcp.client.ServerDiscovery", "com.uzzomcp.client.DiscoveredServer");
            for (String name : names) {
                then(Class.forName(name, true, loader).getClassLoader()).as(name).isSameAs(loader);
            }
        }
    }

    @Test
    void restricted_loader_really_refuses_spring_and_server_classes() throws Exception {
        try (URLClassLoader loader = new RestrictedLoader(new URL[0])) {
            org.assertj.core.api.BDDAssertions.thenThrownBy(() -> Class.forName("org.springframework.stereotype.Component", false, loader))
                .isInstanceOf(ClassNotFoundException.class);
            org.assertj.core.api.BDDAssertions.thenThrownBy(() -> Class.forName("com.uzzomcp.server.UzzoMcpApplication", false, loader))
                .isInstanceOf(ClassNotFoundException.class);
        }
    }

    private static List<String> clientClassNames(Path classes) throws IOException {
        Path root = classes.resolve("com/uzzomcp/client");
        try (Stream<Path> files = Files.walk(root)) {
            return files
                .filter(file -> file.toString().endsWith(".class"))
                .map(file -> classes.relativize(file).toString().replace('\\', '/'))
                .map(file -> file.substring(0, file.length() - ".class".length()).replace('/', '.'))
                .sorted()
                .toList();
        }
    }

    /** Defines the client classes itself and refuses Spring, server, demo and LangChain4j-server-side classes. */
    private static final class RestrictedLoader extends URLClassLoader {

        RestrictedLoader(URL[] urls) {
            super(urls, ClassLoader.getPlatformClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("org.springframework.")
                || name.startsWith("com.uzzomcp.server.")
                || name.startsWith("com.uzzomcp.demo.")) {
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }
    }
}
