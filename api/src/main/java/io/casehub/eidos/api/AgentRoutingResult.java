package io.casehub.eidos.api;

public sealed interface AgentRoutingResult {

    record Routed(
        AgentDescriptor agent,
        ResolvedCapability resolvedCapability,
        double trustScore,
        double diversityBonus,
        AgentRoutingMetadata metadata,
        String reason
    ) implements AgentRoutingResult {}

    record NoneAvailable(String reason) implements AgentRoutingResult {}

    record Escalated(
        String capabilityName,
        EscalationKind kind,
        String reason
    ) implements AgentRoutingResult {}
}
