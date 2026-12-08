package io.casehub.eidos.core.a2a;

import java.util.Objects;

public record A2AInterface(
        String url,
        ProtocolBinding protocolBinding,
        String protocolVersion,
        String tenant
) {
    public A2AInterface {
        Objects.requireNonNull(url);
        Objects.requireNonNull(protocolBinding);
        Objects.requireNonNull(protocolVersion);
    }
}
