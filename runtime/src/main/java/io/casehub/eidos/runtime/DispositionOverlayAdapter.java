package io.casehub.eidos.runtime;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentIdentityOverlay;
import io.casehub.eidos.api.LivedDispositionSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

@ApplicationScoped
public class DispositionOverlayAdapter implements AgentIdentityOverlay {

    private final LivedDispositionSource source;

    @Inject
    public DispositionOverlayAdapter(Instance<LivedDispositionSource> source) {
        this.source = source.isResolvable() ? source.get() : null;
    }

    DispositionOverlayAdapter(LivedDispositionSource source) {
        this.source = source;
    }

    @Override
    public AgentDescriptor apply(AgentDescriptor authored) {
        if (source == null) return authored;
        var effective = source.resolveEffective(
                authored.agentId(), authored.tenancyId(), authored.disposition());
        if (effective == authored.disposition()) return authored;
        return authored.toBuilder().disposition(effective).build();
    }

    @Override
    public int priority() { return 1000; }
}
