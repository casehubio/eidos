package io.casehub.eidos.core.a2a;

import java.util.List;
import java.util.Objects;

public record A2AAgentCard(
        String name,
        String description,
        String version,
        List<A2AInterface> supportedInterfaces,
        A2ACapabilities capabilities,
        List<String> defaultInputModes,
        List<String> defaultOutputModes,
        List<A2ASkill> skills,
        A2AProvider provider,
        List<A2ASignature> signatures
) {
    public A2AAgentCard {
        Objects.requireNonNull(name);
        Objects.requireNonNull(description);
        Objects.requireNonNull(version);
        Objects.requireNonNull(supportedInterfaces);
        Objects.requireNonNull(capabilities);
        Objects.requireNonNull(defaultInputModes);
        Objects.requireNonNull(defaultOutputModes);
        Objects.requireNonNull(skills);
        supportedInterfaces = List.copyOf(supportedInterfaces);
        defaultInputModes = List.copyOf(defaultInputModes);
        defaultOutputModes = List.copyOf(defaultOutputModes);
        skills = List.copyOf(skills);
        signatures = signatures != null ? List.copyOf(signatures) : List.of();
    }

    public A2AAgentCard withSignatures(List<A2ASignature> newSignatures) {
        return new A2AAgentCard(name, description, version, supportedInterfaces,
                                capabilities, defaultInputModes, defaultOutputModes, skills,
                                provider, newSignatures);
    }
}
