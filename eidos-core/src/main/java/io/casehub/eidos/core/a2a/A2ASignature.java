package io.casehub.eidos.core.a2a;

import java.util.Objects;

public record A2ASignature(String protectedHeader, String signature) {
    public A2ASignature {
        Objects.requireNonNull(protectedHeader);
        Objects.requireNonNull(signature);
    }
}
