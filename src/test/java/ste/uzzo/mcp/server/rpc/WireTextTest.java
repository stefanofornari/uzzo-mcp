package ste.uzzo.mcp.server.rpc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.BDDAssertions.then;

class WireTextTest implements WireText {

    @Test
    void control_characters_are_escaped() {
        then(escape("a\nb\r\tc\u0000\u2028")).isEqualTo("a\\nb\\r\\tc\\u0000\\u2028");
    }

    @Test
    void plain_text_is_unchanged() {
        then(escape("{\"é\":\"ü\"}")).isEqualTo("{\"é\":\"ü\"}");
    }

    @Test
    void an_unknown_charset_is_utf_8() {
        then(charsetOf("nope")).isEqualTo(java.nio.charset.StandardCharsets.UTF_8);
        then(charsetOf(null)).isEqualTo(java.nio.charset.StandardCharsets.UTF_8);
    }
}
