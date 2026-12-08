package io.casehub.eidos.core.a2a;

import java.util.List;

public record A2ACapabilities(
        Boolean streaming,
        Boolean pushNotifications,
        boolean extendedAgentCard,
        List<A2AExtension> extensions
) {
    public A2ACapabilities {
        extensions = extensions != null ? List.copyOf(extensions) : List.of();
    }
}
