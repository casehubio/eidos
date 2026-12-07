package io.casehub.eidos.runtime;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentIdentityOverlay;
import io.casehub.eidos.api.AgentRegistry;

import java.util.List;
import java.util.function.UnaryOperator;

public class TestEffectiveAgentResolverFactory {

    public static EffectiveAgentResolver noOverlays(AgentRegistry registry) {
        return new EffectiveAgentResolver(registry, List.of());
    }

    public static EffectiveAgentResolver withOverlay(AgentRegistry registry,
                                                       UnaryOperator<AgentDescriptor> overlay) {
        return new EffectiveAgentResolver(registry, List.of(new AgentIdentityOverlay() {
            @Override public int priority() { return 1; }
            @Override public AgentDescriptor apply(AgentDescriptor d) { return overlay.apply(d); }
        }));
    }
}
