package io.casehub.eidos.core.a2a;

import java.util.Map;
import java.util.Objects;

public record A2AExtension(String name, Map<String, Object> data) {
    public A2AExtension {
        Objects.requireNonNull(name);
        Objects.requireNonNull(data);
        data = Map.copyOf(data);
    }
}
