package io.casehub.eidos.core.a2a;

import java.util.Objects;

public record A2AProvider(String organization) {
    public A2AProvider {
        Objects.requireNonNull(organization);
    }
}
