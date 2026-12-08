package io.casehub.eidos.core.a2a;

import java.util.Map;

public final class A2AMimeMapper {

    private static final Map<String, String> KNOWN_TYPES = Map.of(
            "text", "text/plain",
            "code", "text/plain",
            "json", "application/json",
            "xml", "application/xml",
            "html", "text/html",
            "markdown", "text/markdown",
            "image", "image/*",
            "audio", "audio/*",
            "video", "video/*",
            "binary", "application/octet-stream"
    );

    private A2AMimeMapper() {}

    public static String toMimeType(String eidosType) {
        if (eidosType == null || eidosType.isBlank()) {
            return "application/octet-stream";
        }
        var mapped = KNOWN_TYPES.get(eidosType.toLowerCase());
        return mapped != null ? mapped : "application/x-eidos-" + eidosType.toLowerCase();
    }
}
