package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.DescriptorTemplate;
import io.casehub.eidos.api.TemplateRegistry;
import io.casehub.eidos.core.renderer.EidosRenderPipeline;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class EidosExtensionBuilderTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void extension_includes_schema_version() {
        var ext = buildExtension(minimalDescriptor());
        assertEquals("1.0", ext.get("schemaVersion"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void extension_includes_slot_with_value() {
        var ext = buildExtension(minimalDescriptor());
        var slot = (Map<String, Object>) ext.get("slot");
        assertNotNull(slot);
        assertEquals("reviewer", slot.get("value"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void extension_includes_routing_signals_per_capability() {
        var cap = AgentCapability.builder().name("code-review")
                .qualityHint(0.95).latencyHintP50Ms(150L).build();
        var descriptor = descriptorWithCaps(List.of(cap));
        var ext = buildExtension(descriptor);
        var routing = (Map<String, Object>) ext.get("routingSignals");
        assertNotNull(routing);
        var reviewSignals = (Map<String, Object>) routing.get("code-review");
        assertEquals(0.95, ((Number) reviewSignals.get("qualityHint")).doubleValue(), 0.001);
        assertEquals(150, ((Number) reviewSignals.get("latencyHintP50Ms")).longValue());
    }

    @Test
    void extension_omits_null_fields() {
        var ext = buildExtension(minimalDescriptor());
        assertFalse(ext.containsKey("archetype"));
        assertFalse(ext.containsKey("disposition"));
        assertFalse(ext.containsKey("dispositionProfile"));
    }

    @Test
    void extension_omits_routing_when_no_signals() {
        var cap = AgentCapability.builder().name("review").build();
        var descriptor = descriptorWithCaps(List.of(cap));
        var ext = buildExtension(descriptor);
        assertFalse(ext.containsKey("routingSignals"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void extension_includes_cost_hint() {
        var cap = AgentCapability.builder().name("plan")
                .costHint("low").build();
        var descriptor = descriptorWithCaps(List.of(cap));
        var ext = buildExtension(descriptor);
        var routing = (Map<String, Object>) ext.get("routingSignals");
        var planSignals = (Map<String, Object>) routing.get("plan");
        assertEquals("low", planSignals.get("costHint"));
    }

    private Map<String, Object> buildExtension(AgentDescriptor descriptor) {
        var pipeline = new EidosRenderPipeline(
                new StubVocabularyRegistry(Map.of()), stubTemplateRegistry(), mapper);
        return EidosExtensionBuilder.build(descriptor, pipeline, mapper);
    }

    private AgentDescriptor minimalDescriptor() {
        return AgentDescriptor.builder()
                .agentId("test-agent").name("Test").tenancyId("test")
                .slot("reviewer").build();
    }

    private AgentDescriptor descriptorWithCaps(List<AgentCapability> caps) {
        return AgentDescriptor.builder()
                .agentId("test-agent").name("Test").tenancyId("test")
                .slot("reviewer").capabilities(caps).build();
    }

    private TemplateRegistry stubTemplateRegistry() {
        return new TemplateRegistry() {
            @Override public void register(DescriptorTemplate t) {}
            @Override public Optional<DescriptorTemplate> resolve(String id) { return Optional.empty(); }
            @Override public List<DescriptorTemplate> all() { return List.of(); }
        };
    }
}
