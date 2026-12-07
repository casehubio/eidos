package io.casehub.eidos.api;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgentRoutingResultTest {

    @Test
    void metadata_construction() {
        var meta = new AgentRoutingMetadata(0.95, new MatchDegree.Exact(),
            Map.of(DispositionAxis.AUTONOMY, new MatchDegree.Plugin(1)));
        assertEquals(0.95, meta.epistemicScore());
        assertInstanceOf(MatchDegree.Exact.class, meta.interactionTypeMatch());
        assertEquals(1, meta.dispositionMatches().size());
    }

    @Test
    void metadata_nulls_for_unqueried_dimensions() {
        var meta = new AgentRoutingMetadata(null, null, Map.of());
        assertNull(meta.epistemicScore());
        assertNull(meta.interactionTypeMatch());
        assertTrue(meta.dispositionMatches().isEmpty());
    }

    @Test
    void metadata_allows_null_values_in_disposition_map() {
        var prefs = new java.util.LinkedHashMap<DispositionAxis, MatchDegree>();
        prefs.put(DispositionAxis.AUTONOMY, null);
        prefs.put(DispositionAxis.CONFLICT_MODE, new MatchDegree.Exact());
        var meta = new AgentRoutingMetadata(null, null, prefs);
        assertNull(meta.dispositionMatches().get(DispositionAxis.AUTONOMY));
        assertInstanceOf(MatchDegree.Exact.class,
            meta.dispositionMatches().get(DispositionAxis.CONFLICT_MODE));
    }

    @Test
    void routed_result() {
        var descriptor = minimal("agent-1", "t1");
        var meta = new AgentRoutingMetadata(null, null, Map.of());
        var result = new AgentRoutingResult.Routed(
            descriptor, null, 0.8, 0.0, meta, "test");
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
        assertEquals("agent-1", result.agent().agentId());
    }

    @Test
    void none_available_result() {
        var result = new AgentRoutingResult.NoneAvailable("no agents");
        assertInstanceOf(AgentRoutingResult.NoneAvailable.class, result);
        assertEquals("no agents", result.reason());
    }

    @Test
    void escalated_result() {
        var result = new AgentRoutingResult.Escalated(
            "code-review", EscalationKind.NO_QUALIFIED_AGENT, "none found");
        assertInstanceOf(AgentRoutingResult.Escalated.class, result);
    }

    @Test
    void candidate_construction() {
        var descriptor = minimal("agent-1", "t1");
        var meta = new AgentRoutingMetadata(null, null, Map.of());
        var candidate = new AgentRoutingCandidate(descriptor, null, meta);
        assertEquals("agent-1", candidate.agent().agentId());
        assertSame(meta, candidate.metadata());
    }

    @Test
    void candidate_requires_agent() {
        var meta = new AgentRoutingMetadata(null, null, Map.of());
        assertThrows(NullPointerException.class, () ->
            new AgentRoutingCandidate(null, null, meta));
    }

    @Test
    void candidate_requires_metadata() {
        assertThrows(NullPointerException.class, () ->
            new AgentRoutingCandidate(minimal("a", "t"), null, null));
    }

    @Test
    void sealed_exhaustiveness() {
        AgentRoutingResult result = new AgentRoutingResult.NoneAvailable("test");
        var msg = switch (result) {
            case AgentRoutingResult.Routed r -> "routed";
            case AgentRoutingResult.NoneAvailable n -> "none";
            case AgentRoutingResult.Escalated e -> "escalated";
        };
        assertEquals("none", msg);
    }

    private static AgentDescriptor minimal(String agentId, String tenancyId) {
        return AgentDescriptor.builder()
            .agentId(agentId).name(agentId).slot("test").tenancyId(tenancyId)
            .build();
    }
}
