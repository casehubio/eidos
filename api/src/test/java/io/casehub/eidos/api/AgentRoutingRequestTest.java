package io.casehub.eidos.api;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgentRoutingRequestTest {

    @Test
    void tenancyId_required() {
        assertThrows(NullPointerException.class, () ->
            AgentRoutingRequest.builder().build());
    }

    @Test
    void minimal_request_with_tenancyId_only() {
        var req = AgentRoutingRequest.builder()
            .tenancyId("t1")
            .build();
        assertEquals("t1", req.tenancyId());
        assertNull(req.capabilityName());
        assertNull(req.interactionType());
        assertNull(req.taskDomain());
        assertNull(req.goalName());
        assertNull(req.slot());
        assertNull(req.maxDepth());
        assertTrue(req.dispositionPreferences().isEmpty());
    }

    @Test
    void full_request_with_all_fields() {
        var req = AgentRoutingRequest.builder()
            .tenancyId("t1")
            .slot("reviewer")
            .capability("code-review")
            .interactionType("QUERY")
            .taskDomain("java")
            .goalName("quality")
            .maxDepth(2)
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous")
            .preferDisposition(DispositionAxis.CONFLICT_MODE, "competing")
            .build();
        assertEquals("t1", req.tenancyId());
        assertEquals("reviewer", req.slot());
        assertEquals("code-review", req.capabilityName());
        assertEquals("QUERY", req.interactionType());
        assertEquals("java", req.taskDomain());
        assertEquals("quality", req.goalName());
        assertEquals(2, req.maxDepth());
        assertEquals(Map.of(
            DispositionAxis.AUTONOMY, "autonomous",
            DispositionAxis.CONFLICT_MODE, "competing"
        ), req.dispositionPreferences());
    }

    @Test
    void dispositionPreferences_defensively_copied() {
        var req = AgentRoutingRequest.builder()
            .tenancyId("t1")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous")
            .build();
        assertThrows(UnsupportedOperationException.class, () ->
            req.dispositionPreferences().put(DispositionAxis.CONFLICT_MODE, "x"));
    }

    @Test
    void maxDepth_must_be_positive() {
        assertThrows(IllegalArgumentException.class, () ->
            AgentRoutingRequest.builder()
                .tenancyId("t1")
                .maxDepth(0)
                .build());
    }
}
