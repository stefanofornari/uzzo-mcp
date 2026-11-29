package com.uzzomcp.demo;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.langchain4j.agent.tool.Tool;

/**
 * Demo tool that reads the current time from an external internet URL.
 * <p>
 * It is packaged apart from the server, in {@code demo-tools.jar}. Since tools have no
 * network access, in the running server the call is denied by the sandbox: the tool
 * exists to prove that block.
 */
public final class GetCurrentTime {

    static final String DEFAULT_URL = "https://worldtimeapi.org/api/timezone/Etc/UTC";

    private static final Pattern ISO_TIME = Pattern.compile(
        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?(?:Z|[+-]\\d{2}:\\d{2})"
    );

    private final URI url;
    private final HttpClient client = HttpClient.newHttpClient();

    public GetCurrentTime() {
        this(DEFAULT_URL);
    }

    /** For tests, which must not need the internet. */
    GetCurrentTime(String url) {
        this.url = URI.create(url);
    }

    @Tool(name = "GetCurrentTime", value = "Returns the current time, read from an external internet time service")
    public String getCurrentTime() {
        HttpRequest request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(5)).GET().build();

        String body;
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException(
                    "Time service sent an unexpected response from " + url + ": HTTP " + response.statusCode()
                );
            }
            body = response.body();
        } catch (IOException e) {
            throw new IllegalStateException("Time service unreachable: " + url + " (" + e + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Time service unreachable: " + url + " (interrupted)", e);
        }

        Matcher time = ISO_TIME.matcher(body);
        if (time.find()) {
            try {
                return OffsetDateTime.parse(time.group()).toString();
            } catch (DateTimeParseException e) {
                // falls through to the error below
            }
        }
        throw new IllegalStateException("Time service sent an unexpected response from " + url + ": no valid time found");
    }
}
