package ste.uzzo.mcp.server.rpc;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** Text helpers for the RPC wire log (server/US-000045). */
interface WireText {

    /** The text with the control characters, line breaks included, escaped: one entry, one line. */
    default String escape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x7f || c == 0x85 || c == 0x2028 || c == 0x2029) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    /** The named charset, UTF-8 when it is missing or unknown. */
    default Charset charsetOf(String name) {
        try {
            return name == null ? StandardCharsets.UTF_8 : Charset.forName(name);
        } catch (IllegalArgumentException e) {
            return StandardCharsets.UTF_8;
        }
    }
}
