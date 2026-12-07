package ste.uzzo.mcp.server.sandbox;

/**
 * What a grant means, in plain words for the person who has to decide on it
 * (server/US-000027). The resource is text of an agent: it is described, never interpreted.
 *
 * @param kind    what the grant reaches
 * @param text    the grant in a sentence, for example "Read and write files in /home/ste/projects"
 * @param warning what the person should know before granting it; null when there is nothing special
 */
public record GrantDescription(Kind kind, String text, String warning) {

    public enum Kind { FILES, INTERNET, UNKNOWN }

    /** The description of a resource such as {@code fs:rw:/dir} or {@code https:r:/}. */
    public static GrantDescription of(String resource) {
        String value = resource == null ? "" : resource;
        if (value.startsWith("fs:ro:")) {
            return new GrantDescription(Kind.FILES, "Read files in " + value.substring("fs:ro:".length()), null);
        }
        if (value.startsWith("fs:rw:")) {
            return new GrantDescription(Kind.FILES, "Read and write files in " + value.substring("fs:rw:".length()),
                "Includes creating, changing and deleting files.");
        }
        if (InternetGrant.parse(value).filter(g -> g == InternetGrant.HTTPS).isPresent()) {
            return new GrantDescription(Kind.INTERNET, "Connect to any website over HTTPS",
                "Any host: the agent can send and receive data from anywhere on the internet.");
        }
        if (InternetGrant.parse(value).filter(g -> g == InternetGrant.HTTP).isPresent()) {
            return new GrantDescription(Kind.INTERNET, "Connect to any website over HTTP (not encrypted)",
                "Any host, and what is sent can be read on the way.");
        }
        return new GrantDescription(Kind.UNKNOWN, value, "Not a grant this server knows.");
    }
}
