package io.casehub.eidos.core.a2a;

import java.util.List;
import java.util.Objects;

public record A2AServerConfig(
        List<A2AInterface> interfaces,
        boolean streaming,
        boolean pushNotifications
) {
    public A2AServerConfig {
        Objects.requireNonNull(interfaces);
        interfaces = List.copyOf(interfaces);
        if (interfaces.isEmpty()) {
            throw new IllegalArgumentException("At least one interface required");
        }
    }
}
