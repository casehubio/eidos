package io.casehub.eidos.core.a2a;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class A2ADescriptionSynthesizerTest {

    @Test
    void short_briefing_used_directly() {
        var descriptor = descriptorWith("reviewer", null,
                "Reviews code carefully", List.of("code-review"));
        var result = A2ADescriptionSynthesizer.synthesize(descriptor, null);
        assertEquals("Reviews code carefully", result);
    }

    @Test
    void long_briefing_triggers_structural_fallback_when_no_llm() {
        var longBriefing = "A".repeat(201);
        var descriptor = descriptorWith("reviewer", null,
                longBriefing, List.of("code-review"));
        var result = A2ADescriptionSynthesizer.synthesize(descriptor, null);
        assertTrue(result.contains("reviewer"));
        assertTrue(result.contains("code-review"));
    }

    @Test
    void structural_fallback_includes_slot_and_capabilities() {
        var descriptor = descriptorWith("planner", null,
                null, List.of("estimation", "sprint-planning"));
        var result = A2ADescriptionSynthesizer.synthesize(descriptor, null);
        assertTrue(result.contains("planner"));
        assertTrue(result.contains("estimation"));
        assertTrue(result.contains("sprint-planning"));
    }

    @Test
    void structural_fallback_includes_archetype_when_present() {
        var descriptor = descriptorWith("reviewer", "detective",
                null, List.of("code-review"));
        var result = A2ADescriptionSynthesizer.synthesize(descriptor, null);
        assertTrue(result.contains("detective"));
    }

    @Test
    void no_capabilities_still_produces_description() {
        var descriptor = descriptorWith("coordinator", null,
                null, List.of());
        var result = A2ADescriptionSynthesizer.synthesize(descriptor, null);
        assertTrue(result.contains("coordinator"));
        assertFalse(result.isBlank());
    }

    @Test
    void structural_fallback_pluralizes_capabilities() {
        var single = descriptorWith("reviewer", null, null, List.of("review"));
        var multi = descriptorWith("reviewer", null, null, List.of("review", "plan"));
        assertTrue(A2ADescriptionSynthesizer.synthesize(single, null).contains("capability"));
        assertTrue(A2ADescriptionSynthesizer.synthesize(multi, null).contains("capabilities"));
    }

    private AgentDescriptor descriptorWith(String slot, String archetype,
                                            String briefing, List<String> capNames) {
        var caps = capNames.stream()
                .map(name -> AgentCapability.builder().name(name).build())
                .toList();
        return AgentDescriptor.builder()
                .agentId("test-agent").name("Test Agent").tenancyId("test")
                .slot(slot).archetype(archetype).briefing(briefing)
                .capabilities(caps).build();
    }
}
