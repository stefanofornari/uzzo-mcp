package ste.uzzo.mcp.demo;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

import dev.langchain4j.agent.tool.Tool;

/**
 * Demo tool that reads the public IP address of the network from an external internet URL.
 * <p>
 * It is packaged apart from the server, in {@code demo-tools.jar}. Tools have no network
 * access unless the agent's session has been granted it: without an https grant the call is
 * denied by the sandbox, and the tool exists to prove that block (sandbox/US-000006); with
 * an https grant it returns the address (sandbox/US-000025).
 */
public final class GetPublicAddress {

    /** Answers with the caller's address as plain text. */
    static final String DEFAULT_URL = "https://api.ipify.org";

    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    private static final Pattern IPV6_CHARS = Pattern.compile("[0-9a-fA-F:.]+");

    private final URI url;

    public GetPublicAddress() {
        this(DEFAULT_URL);
    }

    /** For tests, which must not need the internet. */
    GetPublicAddress(String url) {
        this.url = URI.create(url);
    }

    @Tool(name = "GetPublicAddress", value = "Returns the public IP address of this network, read from an external internet service")
    public String getPublicAddress() {
        HttpRequest request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(5)).GET().build();

        String body;
        try {
            // created here, not in the constructor: the sandbox denies it to tools, and a tool whose
            // construction is denied would not be listed at all, instead of being denied when called
            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw unexpected("HTTP " + response.statusCode());
            }
            body = response.body().trim();
        } catch (IOException e) {
            throw new IllegalStateException("Address service unreachable: " + url + " (" + e + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Address service unreachable: " + url + " (interrupted)", e);
        }

        if (!isAddress(body)) {
            throw unexpected("not an IP address");
        }
        return body;
    }

    private IllegalStateException unexpected(String reason) {
        return new IllegalStateException("Address service sent an unexpected response from " + url + ": " + reason);
    }

    /** True for an IPv4 or IPv6 literal; never resolves a name. */
    private static boolean isAddress(String text) {
        var ipv4 = IPV4.matcher(text);
        if (ipv4.matches()) {
            for (int group = 1; group <= 4; group++) {
                if (Integer.parseInt(ipv4.group(group)) > 255) {
                    return false;
                }
            }
            return true;
        }

        // only hex digits, colons and dots, with a colon: a literal, so no lookup happens
        if (text.indexOf(':') >= 0 && IPV6_CHARS.matcher(text).matches()) {
            try {
                InetAddress.getByName(text);
                return true;
            } catch (UnknownHostException e) {
                return false;
            }
        }
        return false;
    }
}
