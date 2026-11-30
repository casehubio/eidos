package io.casehub.eidos.memory;

import io.casehub.eidos.api.AgentObservabilitySnapshot;
import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import java.util.Set;
import io.casehub.eidos.api.TrustObservabilitySignal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryTrustObservabilityCollectorTest {

    private InMemoryTrustObservabilityCollector collector;

    @BeforeEach
    void setUp() {
        collector = new InMemoryTrustObservabilityCollector();
    }

    @Test
    void emptySnapshotWhenNoSignals() {
        var snap = collector.snapshot("tenant-1");
        assertEquals(0, snap.independenceComputationCount());
        assertEquals(0, snap.independenceCapActivations());
        assertEquals(0.0, snap.avgSameUnitShare());
        assertEquals(0, snap.diversityComputationCount());
        assertTrue(snap.perAgent().isEmpty());
    }

    @Test
    void emptyAgentSnapshotWhenNoSignals() {
        assertEquals(AgentObservabilitySnapshot.EMPTY, collector.snapshot("t1", "a1"));
    }

    @Test
    void independenceSignalAccumulatesCorrectly() {
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a1", "cap", "dim", Instant.now(), 4, 2, 0.667, true, 0.72));
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a1", "cap", "dim", Instant.now(), 2, 4, 0.333, false, 1.0));

        var snap = collector.snapshot("t1");
        assertEquals(2, snap.independenceComputationCount());
        assertEquals(1, snap.independenceCapActivations());
        assertEquals(0.5, snap.avgSameUnitShare(), 0.01);
    }

    @Test
    void diversitySignalAccumulatesCorrectly() {
        collector.record(new TrustObservabilitySignal.DiversitySignal(
                "t1", "a1", Instant.now(),
                new EvidenceDiversityAssessment(3, 2, 0, 0, 0.0, 0, Set.of(), EvidenceDiversityLevel.DIVERSE, List.of())));
        collector.record(new TrustObservabilitySignal.DiversitySignal(
                "t1", "a1", Instant.now(),
                new EvidenceDiversityAssessment(5, 0, 1, 0, 0.0, 0, Set.of(), EvidenceDiversityLevel.HOMOGENEOUS, List.of())));

        var snap = collector.snapshot("t1");
        assertEquals(2, snap.diversityComputationCount());
        assertEquals(1L, snap.diversityDistribution().get(EvidenceDiversityLevel.DIVERSE));
        assertEquals(1L, snap.diversityDistribution().get(EvidenceDiversityLevel.HOMOGENEOUS));
    }

    @Test
    void perAgentBreakdownInTenancySnapshot() {
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a1", "cap", "dim", Instant.now(), 4, 2, 0.667, true, 0.72));
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a2", "cap", "dim", Instant.now(), 1, 5, 0.167, false, 1.0));

        var snap = collector.snapshot("t1");
        assertEquals(2, snap.independenceComputationCount());
        assertEquals(2, snap.perAgent().size());
        assertTrue(snap.perAgent().containsKey("a1"));
        assertTrue(snap.perAgent().containsKey("a2"));
        assertEquals(1, snap.perAgent().get("a1").independenceCapActivations());
        assertEquals(0, snap.perAgent().get("a2").independenceCapActivations());
    }

    @Test
    void agentSnapshotReturnsAgentOnly() {
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a1", "cap", "dim", Instant.now(), 4, 2, 0.667, true, 0.72));
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a2", "cap", "dim", Instant.now(), 1, 5, 0.167, false, 1.0));

        var a1 = collector.snapshot("t1", "a1");
        assertEquals(1, a1.independenceComputationCount());
        assertEquals(1, a1.independenceCapActivations());

        var a2 = collector.snapshot("t1", "a2");
        assertEquals(1, a2.independenceComputationCount());
        assertEquals(0, a2.independenceCapActivations());
    }

    @Test
    void differentTenanciesAreIsolated() {
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a1", "cap", "dim", Instant.now(), 4, 2, 0.667, true, 0.72));
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t2", "a1", "cap", "dim", Instant.now(), 1, 5, 0.167, false, 1.0));

        assertEquals(1, collector.snapshot("t1").independenceComputationCount());
        assertEquals(1, collector.snapshot("t2").independenceComputationCount());
        assertEquals(1, collector.snapshot("t1").independenceCapActivations());
        assertEquals(0, collector.snapshot("t2").independenceCapActivations());
    }

    @Test
    void tenancySnapshotAveragesAcrossAgents() {
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a1", "cap", "dim", Instant.now(), 4, 1, 0.8, true, 0.5));
        collector.record(new TrustObservabilitySignal.IndependenceSignal(
                "t1", "a2", "cap", "dim", Instant.now(), 1, 4, 0.2, false, 1.0));

        var snap = collector.snapshot("t1");
        assertEquals(0.5, snap.avgSameUnitShare(), 0.01);
    }

    @Test
    void diversityDistributionAggregatesAcrossAgents() {
        collector.record(new TrustObservabilitySignal.DiversitySignal(
                "t1", "a1", Instant.now(),
                new EvidenceDiversityAssessment(1, 3, 0, 0, 0.0, 0, Set.of(), EvidenceDiversityLevel.DIVERSE, List.of())));
        collector.record(new TrustObservabilitySignal.DiversitySignal(
                "t1", "a2", Instant.now(),
                new EvidenceDiversityAssessment(5, 0, 0, 0, 0.0, 0, Set.of(), EvidenceDiversityLevel.HOMOGENEOUS, List.of())));
        collector.record(new TrustObservabilitySignal.DiversitySignal(
                "t1", "a2", Instant.now(),
                new EvidenceDiversityAssessment(2, 3, 0, 0, 0.0, 0, Set.of(), EvidenceDiversityLevel.DIVERSE, List.of())));

        var snap = collector.snapshot("t1");
        assertEquals(3, snap.diversityComputationCount());
        assertEquals(2L, snap.diversityDistribution().get(EvidenceDiversityLevel.DIVERSE));
        assertEquals(1L, snap.diversityDistribution().get(EvidenceDiversityLevel.HOMOGENEOUS));
    }
}
