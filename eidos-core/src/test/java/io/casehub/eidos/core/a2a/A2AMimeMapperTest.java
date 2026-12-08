package io.casehub.eidos.core.a2a;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class A2AMimeMapperTest {

    @Test
    void known_types_mapped() {
        assertEquals("text/plain", A2AMimeMapper.toMimeType("text"));
        assertEquals("text/plain", A2AMimeMapper.toMimeType("code"));
        assertEquals("application/json", A2AMimeMapper.toMimeType("json"));
        assertEquals("text/html", A2AMimeMapper.toMimeType("html"));
        assertEquals("text/markdown", A2AMimeMapper.toMimeType("markdown"));
    }

    @Test
    void unknown_type_uses_vendor_prefix() {
        assertEquals("application/x-eidos-review", A2AMimeMapper.toMimeType("review"));
        assertEquals("application/x-eidos-diagram", A2AMimeMapper.toMimeType("diagram"));
    }

    @Test
    void null_and_blank_handled() {
        assertEquals("application/octet-stream", A2AMimeMapper.toMimeType(null));
        assertEquals("application/octet-stream", A2AMimeMapper.toMimeType(""));
        assertEquals("application/octet-stream", A2AMimeMapper.toMimeType("  "));
    }

    @Test
    void case_insensitive() {
        assertEquals("text/plain", A2AMimeMapper.toMimeType("Text"));
        assertEquals("application/json", A2AMimeMapper.toMimeType("JSON"));
    }
}
