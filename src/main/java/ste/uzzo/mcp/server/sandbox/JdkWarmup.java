package ste.uzzo.mcp.server.sandbox;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Makes the JDK initialise what harmless tool code uses most (text and date formatting, time
 * zones, regular expressions, random numbers, digests, threads, logging, GZIP compression, records, serialization,
 * the HTTP client),
 * before the {@link SandboxSecurityManager} is installed.
 * <p>
 * The JDK reads files and properties the first time it needs them (locale data, the time zone
 * database, the security providers). If that first time were while a tool is on the call stack,
 * it would be denied, and a failed initialisation stays failed for the whole JVM, the server
 * included. Done here, by server code, it is done once and tools find it ready.
 * <p>
 * Only what is listed is warmed up: a tool that is the first to use another corner of the JDK
 * may be denied what that initialisation needs.
 */
final class JdkWarmup {

    private record Sample(int number, String text) {
    }

    private enum Color {
        RED, GREEN
    }

    private JdkWarmup() {
    }

    /** Never throws: a step that fails is only skipped. */
    static void run() {
        step(() -> String.format("%s %d %.2f %,d", "a", 1, 2.5, 1_000_000));
        step(() -> String.format(Locale.US, "%tB %<te", new Date()));
        step(() -> LocalDate.now() + " " + ZonedDateTime.now());
        step(() -> DateTimeFormatter.ofPattern("EEEE d MMMM yyyy").format(LocalDate.now()));
        step(() -> Locale.getDefault() + TimeZone.getDefault().getID());
        step(() -> NumberFormat.getInstance().format(1234.5) + DateFormat.getDateInstance().format(new Date()));
        step(() -> Pattern.compile("(\\w+)@(\\w+)\\.com").matcher("a@b.com").matches());
        step(() -> IntStream.range(0, 100).boxed().collect(Collectors.groupingBy(i -> i % 3)));
        step(() -> new BigDecimal("1.5").multiply(new BigDecimal("2")).toString() + BigInteger.TEN.pow(5));
        step(() -> UUID.randomUUID().toString() + new Random().nextInt() + Math.random());
        step(() -> new SecureRandom().nextInt());
        step(() -> MessageDigest.getInstance("SHA-256").digest("x".getBytes(StandardCharsets.UTF_8)));
        step(() -> MessageDigest.getInstance("MD5").digest("x".getBytes(StandardCharsets.UTF_8)));
        step(() -> Base64.getDecoder().decode(Base64.getEncoder().encodeToString("héllo".getBytes(StandardCharsets.UTF_8))));
        step(() -> {
            Thread thread = new Thread(() -> { });
            thread.start();
            thread.join();
            return null;
        });
        step(() -> CompletableFuture.supplyAsync(() -> 7).get());
        step(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(1);
            try {
                pool.submit(() -> 1).get();
            } finally {
                pool.shutdown();
            }
            return null;
        });
        step(() -> {
            Logger logger = Logger.getLogger("uzzo.warmup");
            logger.isLoggable(Level.FINE);
            logger.log(Level.FINEST, "warm-up"); // makes the default handlers be set up before the manager is installed
            return new SimpleFormatter().format(new LogRecord(Level.INFO, "warm-up"));
        });
        step(() -> {
            // compression: Deflater, Inflater and CRC32 load libzip.so in their static initialisers; a tool
            // that is the first to use them (JGit writing objects) would be denied and leave them broken
            java.io.ByteArrayOutputStream packed = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(packed)) {
                out.write("warm-up".getBytes(StandardCharsets.UTF_8));
            }
            try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(
                    new java.io.ByteArrayInputStream(packed.toByteArray()))) {
                return in.readAllBytes();
            }
        });
        step(() -> new Sample(1, "x") + " " + new Sample(1, "x").hashCode() + new Sample(1, "x").equals(new Sample(2, "y")));
        step(() -> Color.valueOf("RED").compareTo(Color.GREEN));
        step(() -> {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(new ArrayList<>(List.of("a", 1)));
            }
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return in.readObject();
            }
        });
        step(() -> {
            // the HTTP client: a tool that is the first to create one would fail in class initialisation,
            // and the class would stay broken for everybody
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
            return java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost/")).GET().build().uri() + String.valueOf(client.version());
        });
        step(() -> java.util.concurrent.ThreadLocalRandom.current().nextInt());
        step(() -> {
            // a real request on the loopback, so that what an HttpClient initialises while it works
            // (selector, executors, headers) is not left to the first tool with an internet grant
            com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.start();
            try {
                java.net.URI uri = java.net.URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
                return java.net.http.HttpClient.newHttpClient()
                    .send(java.net.http.HttpRequest.newBuilder(uri).GET().build(), java.net.http.HttpResponse.BodyHandlers.discarding())
                    .statusCode();
            } finally {
                server.stop(0);
            }
        });
        step(() -> {
            // the start of a TLS handshake, against a server that hangs up: the classes of the https path of
            // an HttpClient are initialised here, not by the first tool with an https grant
            try (java.net.ServerSocket server = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
                Thread hangUp = new Thread(() -> {
                    try (java.net.Socket client = server.accept()) {
                        client.getInputStream().read(new byte[16]);
                    } catch (java.io.IOException e) {
                        // the client is gone: fine
                    }
                });
                hangUp.setDaemon(true);
                hangUp.start();
                java.net.URI uri = java.net.URI.create("https://127.0.0.1:" + server.getLocalPort() + "/");
                try {
                    java.net.http.HttpClient.newHttpClient()
                        .send(java.net.http.HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(3)).GET().build(),
                            java.net.http.HttpResponse.BodyHandlers.discarding());
                } catch (java.io.IOException e) {
                    // the handshake fails on purpose
                }
                return null;
            }
        });
        step(() -> Runtime.getRuntime().availableProcessors() + Runtime.getRuntime().totalMemory());
    }

    private interface Step {
        Object run() throws Exception;
    }

    private static void step(Step step) {
        try {
            step.run();
        } catch (Exception | LinkageError e) {
            // only a warm-up: the server starts anyway
        }
    }
}
