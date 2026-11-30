package io.casehub.eidos.api;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TrustObservabilitySnapshotTest {

    @Test
    void agentSnapshotEmptyConstant() {
        var empty = AgentObservabilitySnapshot.EMPTY;
        assertEquals(0, empty.independenceComputationCount());
        assertEquals(0, empty.independenceCapActivations());
        assertEquals(0.0, empty.avgSameUnitShare());
        assertEquals(0, empty.diversityComputationCount());
        assertTrue(empty.diversityDistribution().isEmpty());
    }

    @Test
    void agentSnapshotStoresFields() {
        var dist = Map.of(EvidenceDiversityLevel.DIVERSE, 5L,
                          EvidenceDiversityLevel.HOMOGENEOUS, 2L);
        var snap = new AgentObservabilitySnapshot(10, 3, 0.65, 7, dist);
        assertEquals(10, snap.independenceComputationCount());
        assertEquals(3, snap.independenceCapActivations());
        assertEquals(0.65, snap.avgSameUnitShare(), 0.001);
        assertEquals(7, snap.diversityComputationCount());
        assertEquals(5L, snap.diversityDistribution().get(EvidenceDiversityLevel.DIVERSE));
    }

    @Test
    void agentSnapshotDiversityDistributionIsImmutable() {
        var dist = new HashMap<>(Map.of(EvidenceDiversityLevel.DIVERSE, 5L));
        var snap = new AgentObservabilitySnapshot(1, 0, 0.5, 1, dist);
        assertThrows(UnsupportedOperationException.class, () ->
                snap.diversityDistribution().put(EvidenceDiversityLevel.UNKNOWN, 1L));
    }

    @Test
    void agentSnapshotRejectsNegativeIndependenceCount() {
        assertThrows(IllegalArgumentException.class, () ->
                new AgentObservabilitySnapshot(-1, 0, 0.0, 0, Map.of()));
    }

    @Test
    void agentSnapshotRejectsNegativeCapActivations() {
        assertThrows(IllegalArgumentException.class, () ->
                new AgentObservabilitySnapshot(0, -1, 0.0, 0, Map.of()));
    }

    @Test
    void agentSnapshotRejectsNegativeDiversityCount() {
        assertThrows(IllegalArgumentException.class, () ->
                new AgentObservabilitySnapshot(0, 0, 0.0, -1, Map.of()));
    }

    @Test
    void agentSnapshotRejectsNaNAvg() {
        assertThrows(IllegalArgumentException.class, () ->
                new AgentObservabilitySnapshot(1, 0, Double.NaN, 0, Map.of()));
    }

    @Test
    void agentSnapshotRejectsNullDistribution() {
        assertThrows(NullPointerException.class, () ->
                new AgentObservabilitySnapshot(0, 0, 0.0, 0, null));
    }

    @Test
    void trustSnapshotEmptyConstant() {
        var empty = TrustObservabilitySnapshot.EMPTY;
        assertEquals(0, empty.independenceComputationCount());
        assertEquals(0, empty.independenceCapActivations());
        assertEquals(0.0, empty.avgSameUnitShare());
        assertEquals(0, empty.diversityComputationCount());
        assertTrue(empty.diversityDistribution().isEmpty());
        assertTrue(empty.perAgent().isEmpty());
    }

    @Test
    void trustSnapshotPerAgentIsImmutable() {
        assertThrows(UnsupportedOperationException.class, () ->
                TrustObservabilitySnapshot.EMPTY.perAgent()
                        .put("agent-1", AgentObservabilitySnapshot.EMPTY));
    }

    @Test
    void trustSnapshotDiversityDistributionIsImmutable() {
        assertThrows(UnsupportedOperationException.class, () ->
                TrustObservabilitySnapshot.EMPTY.diversityDistribution()
                        .put(EvidenceDiversityLevel.DIVERSE, 1L));
    }

    @Test
    void trustSnapshotRejectsNegativeCounts() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustObservabilitySnapshot(-1, 0, 0.0, 0, Map.of(), Map.of()));
    }

    @Test
    void trustSnapshotRejectsNullPerAgent() {
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySnapshot(0, 0, 0.0, 0, Map.of(), null));
    }

    @Test
    void trustSnapshotStoresPerAgent() {
        var agentSnap = new AgentObservabilitySnapshot(5, 2, 0.6, 3,
                Map.of(EvidenceDiversityLevel.DIVERSE, 3L));
        var snap = new TrustObservabilitySnapshot(5, 2, 0.6, 3,
                Map.of(EvidenceDiversityLevel.DIVERSE, 3L),
                Map.of("agent-1", agentSnap));
        assertEquals(1, snap.perAgent().size());
        assertEquals(agentSnap, snap.perAgent().get("agent-1"));
    }
}
