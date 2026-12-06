package io.casehub.eidos.runtime;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentIdentityOverlay;
import io.casehub.eidos.api.AgentRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@ApplicationScoped
public class EffectiveAgentResolver {

    private final AgentRegistry agentRegistry;
    private final List<AgentIdentityOverlay> sortedOverlays;

    @Inject
    public EffectiveAgentResolver(AgentRegistry agentRegistry,
                                   Instance<AgentIdentityOverlay> overlays) {
        this(agentRegistry, overlays.stream().toList());
    }

    EffectiveAgentResolver(AgentRegistry agentRegistry,
                            List<AgentIdentityOverlay> overlays) {
        this.agentRegistry = agentRegistry;
        this.sortedOverlays = sortAndValidate(overlays);
    }

    public Optional<AgentDescriptor> resolve(String agentId, String tenancyId) {
        return agentRegistry.findById(agentId, tenancyId)
                            .map(this::applyOverlays);
    }

    private AgentDescriptor applyOverlays(AgentDescriptor descriptor) {
        if (sortedOverlays.isEmpty()) return descriptor;
        var result = descriptor;
        for (var overlay : sortedOverlays) {
            result = overlay.apply(result);
        }
        assertIdentityInvariance(descriptor, result);
        return result;
    }

    private void assertIdentityInvariance(AgentDescriptor original,
                                           AgentDescriptor result) {
        if (!original.agentId().equals(result.agentId())) {
            throw new IllegalStateException(
                    "Overlay chain mutated identity field: agentId changed from '"
                    + original.agentId() + "' to '" + result.agentId() + "'");
        }
        if (!original.tenancyId().equals(result.tenancyId())) {
            throw new IllegalStateException(
                    "Overlay chain mutated identity field: tenancyId changed from '"
                    + original.tenancyId() + "' to '" + result.tenancyId() + "'");
        }
    }

    private static List<AgentIdentityOverlay> sortAndValidate(
            List<AgentIdentityOverlay> overlays) {
        if (overlays.isEmpty()) return List.of();

        Map<Integer, List<AgentIdentityOverlay>> byPriority = overlays.stream()
                .collect(Collectors.groupingBy(AgentIdentityOverlay::priority));
        byPriority.forEach((priority, group) -> {
            if (group.size() > 1) {
                throw new IllegalStateException(
                        "Duplicate overlay priority " + priority + ": "
                        + group.stream().map(o -> o.getClass().getSimpleName())
                                .collect(Collectors.joining(", ")));
            }
        });

        var sorted = new ArrayList<>(overlays);
        sorted.sort(Comparator.comparingInt(AgentIdentityOverlay::priority));
        return List.copyOf(sorted);
    }
}
