package io.casehub.eidos.api;

import java.util.Objects;

public record AgentRoutingCandidate(
    AgentDescriptor agent,
    ResolvedCapability resolvedCapability,
    AgentRoutingMetadata metadata
) {
    public AgentRoutingCandidate {
        Objects.requireNonNull(agent, "agent");
        Objects.requireNonNull(metadata, "metadata");
    }
}
