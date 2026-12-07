package ste.uzzo.mcp.client;

import java.net.URI;

/**
 * A UzzoMCP server found on the local network.
 *
 * @param name    the name of the DNS-SD instance
 * @param host    the address to connect to (an IP address, or the host name when none was announced)
 * @param port    the port the server listens on
 * @param path    the MCP endpoint path, {@code /mcp} unless the server says otherwise
 * @param version the server version, or an empty text when not announced
 */
public record DiscoveredServer(String name, String host, int port, String path, String version) {

    /** The MCP endpoint of the server, {@code http://host:port/path}. */
    public URI endpoint() {
        String authority = host.contains(":") ? "[" + host + "]" : host;
        return URI.create("http://" + authority + ":" + port + (path.startsWith("/") ? path : "/" + path));
    }
}
