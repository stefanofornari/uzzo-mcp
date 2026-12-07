package ste.uzzo.mcp.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The plain HTTP requests of the library on the MCP session of one client: registering the
 * agent (discovery/US-000031) and ending the session (discovery/US-000032). The session id comes
 * from the MCP transport, so the requests act on the session the tools are called in.
 */
final class ServerSession {

    private static final String SESSION_HEADER = "Mcp-Session-Id";
    /** The person may take their time to answer the dialog of a registration. */
    private static final Duration REGISTER_TIMEOUT = Duration.ofMinutes(5);
    private static final Duration END_TIMEOUT = Duration.ofSeconds(10);

    private final URI endpoint;
    private final Supplier<String> sessionId;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private volatile boolean ended;

    ServerSession(URI endpoint, Supplier<String> sessionId) {
        this.endpoint = endpoint;
        this.sessionId = sessionId;
    }

    String id() {
        return sessionId.get();
    }

    /** @throws SessionEndedException if the session has ended */
    void requireActive() {
        if (ended) {
            throw new SessionEndedException("The MCP session with the server at " + endpoint
                + " has ended: connect again to start a new one.");
        }
    }

    RegistrationResult register(String name, String id, Path basedir, List<String> grants) {
        requireActive();
        String session = sessionId.get();
        if (session == null || session.isBlank()) {
            throw new ServerRequestException("The MCP session has no id: the server did not open one");
        }
        StringBuilder body = new StringBuilder("{\"name\":").append(Json.quote(String.valueOf(name)))
            .append(",\"id\":").append(Json.quote(String.valueOf(id)))
            .append(",\"basedir\":").append(Json.quote(basedir == null ? "" : basedir.toString()))
            .append(",\"grants\":[");
        List<String> wanted = grants == null ? List.of() : grants;
        for (int i = 0; i < wanted.size(); i++) {
            body.append(i == 0 ? "" : ",").append(Json.quote(String.valueOf(wanted.get(i))));
        }
        body.append("]}");

        HttpRequest request = HttpRequest.newBuilder(origin().resolve("/uzzo/register"))
            .timeout(REGISTER_TIMEOUT)
            .header("Content-Type", "application/json")
            .header(SESSION_HEADER, session)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
        HttpResponse<String> response = send(request, "register the agent");
        if (response.statusCode() / 100 != 2) {
            throw new ServerRequestException(errorMessage(response));
        }
        return result(response.body());
    }

    /** Ends the session; ending one that has ended is not an error. */
    void end() {
        if (ended) {
            return;
        }
        String session = sessionId.get();
        if (session != null && !session.isBlank()) {
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(END_TIMEOUT)
                .header(SESSION_HEADER, session)
                .DELETE()
                .build();
            HttpResponse<String> response = send(request, "end the session");
            int status = response.statusCode();
            if (status / 100 != 2 && status != 404) { // 404: the server no longer knows it, which is the goal
                throw new ServerRequestException(errorMessage(response));
            }
        }
        ended = true;
    }

    /** Marks the session as ended without telling the server (the client is closed anyway). */
    void markEnded() {
        ended = true;
    }

    private HttpResponse<String> send(HttpRequest request, String what) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ServerUnavailableException("Cannot " + what + ": the MCP server at " + endpoint
                + " cannot be reached. It may have stopped or moved to another port.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServerUnavailableException("Interrupted while trying to " + what);
        }
    }

    private URI origin() {
        return endpoint.resolve("/");
    }

    private static String errorMessage(HttpResponse<String> response) {
        try {
            if (Json.parse(response.body()) instanceof Map<?, ?> map && map.get("error") instanceof String message) {
                return message;
            }
        } catch (RuntimeException e) {
            // not the JSON of the server: reported below
        }
        return "The server answered with status " + response.statusCode();
    }

    private static RegistrationResult result(String body) {
        try {
            Map<?, ?> map = (Map<?, ?>) Json.parse(body);
            List<RegistrationResult.GrantOutcome> outcomes = new ArrayList<>();
            for (Object item : (List<?>) map.get("grants")) {
                Map<?, ?> grant = (Map<?, ?>) item;
                Object expires = grant.get("expiresAt");
                outcomes.add(new RegistrationResult.GrantOutcome(
                    (String) grant.get("grant"),
                    Boolean.TRUE.equals(grant.get("accepted")),
                    (String) grant.get("lifetime"),
                    expires == null ? null : Instant.parse(expires.toString())));
            }
            return new RegistrationResult((String) map.get("agentId"), outcomes);
        } catch (RuntimeException e) {
            throw new ServerRequestException("The server answered a registration in a form this library does not know");
        }
    }
}
