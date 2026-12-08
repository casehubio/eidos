package io.casehub.eidos.core.a2a;

import java.util.List;
import java.util.Map;

public record A2ACapabilities(
        Boolean streaming,
        Boolean pushNotifications,
        boolean extendedAgentCard,
        List<Map<String, Object>> extensions
) {
    public A2ACapabilities {
        extensions = extensions != null ? List.copyOf(extensions) : List.of();
    }
}
