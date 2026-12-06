package io.casehub.eidos.runtime;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.AgentIdentityOverlay;
import io.casehub.eidos.api.AgentMatch;
import io.casehub.eidos.api.AgentQuery;
import io.casehub.eidos.api.AgentRegistry;
import io.casehub.eidos.api.DispositionValue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EffectiveAgentResolverTest {

    private AgentRegistry storeBackedRegistry() {
        var store = new ConcurrentHashMap<String, AgentDescriptor>();
        return new AgentRegistry() {
            @Override public void register(AgentDescriptor d) { store.put(d.agentId(), d); }
            @Override public Optional<AgentDescriptor> findById(String id, String tid) {
                return Optional.ofNullable(store.get(id)).filter(d -> d.tenancyId().equals(tid));
            }
            @Override public List<AgentMatch> find(AgentQuery q) { return List.of(); }
        };
    }

    private AgentDescriptor descriptor(String id) {
        return AgentDescriptor.builder()
                .agentId(id).name("Agent " + id).slot("default").tenancyId("t1")
                .briefing("original")
                .disposition(AgentDisposition.builder()
                        .dispositionProfile(DispositionValue.of("Fi"), DispositionValue.of("Ne"))
                        .build())
                .build();
    }

    @Test
    void noOverlays_returnsAuthoredDescriptorSameReference() {
        var registry = storeBackedRegistry();
        var desc = descriptor("a1");
        registry.register(desc);

        var resolver = new EffectiveAgentResolver(registry, List.of());
        var result = resolver.resolve("a1", "t1");

        assertThat(result).isPresent();
        assertThat(result.get()).isSameAs(desc);
    }

    @Test
    void singleOverlay_modifiesDescriptor() {
        var registry = storeBackedRegistry();
        registry.register(descriptor("a1"));

        AgentIdentityOverlay overlay = authored ->
                authored.toBuilder().briefing("modified").build();

        var resolver = new EffectiveAgentResolver(registry, List.of(overlay));
        var result = resolver.resolve("a1", "t1");

        assertThat(result).isPresent();
        assertThat(result.get().briefing()).isEqualTo("modified");
        assertThat(result.get().agentId()).isEqualTo("a1");
    }

    @Test
    void multipleOverlays_appliedInPriorityOrder() {
        var registry = storeBackedRegistry();
        registry.register(descriptor("a1"));

        AgentIdentityOverlay first = new AgentIdentityOverlay() {
            @Override public AgentDescriptor apply(AgentDescriptor d) {
                return d.toBuilder().briefing(d.briefing() + "+first").build();
            }
            @Override public int priority() { return 10; }
        };
        AgentIdentityOverlay second = new AgentIdentityOverlay() {
            @Override public AgentDescriptor apply(AgentDescriptor d) {
                return d.toBuilder().briefing(d.briefing() + "+second").build();
            }
            @Override public int priority() { return 20; }
        };

        var resolver = new EffectiveAgentResolver(registry, List.of(second, first));
        var result = resolver.resolve("a1", "t1");

        assertThat(result).isPresent();
        assertThat(result.get().briefing()).isEqualTo("original+first+second");
    }

    @Test
    void overlayReturnsAuthoredUnchanged_sameReference() {
        var registry = storeBackedRegistry();
        var desc = descriptor("a1");
        registry.register(desc);

        AgentIdentityOverlay noOp = authored -> authored;

        var resolver = new EffectiveAgentResolver(registry, List.of(noOp));
        var result = resolver.resolve("a1", "t1");

        assertThat(result).isPresent();
        assertThat(result.get()).isSameAs(desc);
    }

    @Test
    void agentNotFound_returnsEmpty() {
        var registry = storeBackedRegistry();
        var resolver = new EffectiveAgentResolver(registry, List.of());

        assertThat(resolver.resolve("missing", "t1")).isEmpty();
    }

    @Test
    void overlayMutatesAgentId_throwsIllegalStateException() {
        var registry = storeBackedRegistry();
        registry.register(descriptor("a1"));

        AgentIdentityOverlay mutator = authored ->
                authored.toBuilder().agentId("hacked").build();

        var resolver = new EffectiveAgentResolver(registry, List.of(mutator));

        assertThatThrownBy(() -> resolver.resolve("a1", "t1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("agentId");
    }

    @Test
    void overlayMutatesTenancyId_throwsIllegalStateException() {
        var registry = storeBackedRegistry();
        registry.register(descriptor("a1"));

        AgentIdentityOverlay mutator = authored ->
                authored.toBuilder().tenancyId("other-tenant").build();

        var resolver = new EffectiveAgentResolver(registry, List.of(mutator));

        assertThatThrownBy(() -> resolver.resolve("a1", "t1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tenancyId");
    }

    @Test
    void duplicateOverlayPriorities_throwsAtConstruction() {
        var registry = storeBackedRegistry();

        AgentIdentityOverlay a = new AgentIdentityOverlay() {
            @Override public AgentDescriptor apply(AgentDescriptor d) { return d; }
            @Override public int priority() { return 5; }
        };
        AgentIdentityOverlay b = new AgentIdentityOverlay() {
            @Override public AgentDescriptor apply(AgentDescriptor d) { return d; }
            @Override public int priority() { return 5; }
        };

        assertThatThrownBy(() -> new EffectiveAgentResolver(registry, List.of(a, b)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("5");
    }
}
