package io.casehub.eidos.api;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TrustObservabilitySignalTest {

    @Test
    void independenceSignalStoresAllFields() {
        var now = Instant.now();
        var signal = new TrustObservabilitySignal.IndependenceSignal(
                "tenant-1", "agent-1", "code-review", "behavioral", now,
                5, 3, 0.625, true, 0.72);
        assertEquals("tenant-1", signal.tenancyId());
        assertEquals("agent-1", signal.scoredAgentId());
        assertEquals("code-review", signal.capabilityTag());
        assertEquals("behavioral", signal.trustDimension());
        assertEquals(now, signal.occurredAt());
        assertEquals(5, signal.sameUnitCount());
        assertEquals(3, signal.crossUnitCount());
        assertEquals(0.625, signal.sameUnitShare(), 0.001);
        assertTrue(signal.capActivated());
        assertEquals(0.72, signal.appliedWeight(), 0.001);
    }

    @Test
    void independenceSignalRejectsNullTenancyId() {
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        null, "agent-1", "cap", "dim", Instant.now(),
                        1, 1, 0.5, false, 1.0));
    }

    @Test
    void independenceSignalRejectsNullScoredAgentId() {
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", null, "cap", "dim", Instant.now(),
                        1, 1, 0.5, false, 1.0));
    }

    @Test
    void independenceSignalRejectsNullOccurredAt() {
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", "agent-1", "cap", "dim", null,
                        1, 1, 0.5, false, 1.0));
    }

    @Test
    void independenceSignalRejectsNegativeSameUnitCount() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", "agent-1", "cap", "dim", Instant.now(),
                        -1, 1, 0.5, false, 1.0));
    }

    @Test
    void independenceSignalRejectsNegativeCrossUnitCount() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", "agent-1", "cap", "dim", Instant.now(),
                        1, -1, 0.5, false, 1.0));
    }

    @Test
    void independenceSignalRejectsNaNShare() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", "agent-1", "cap", "dim", Instant.now(),
                        1, 1, Double.NaN, false, 1.0));
    }

    @Test
    void independenceSignalRejectsShareAboveOne() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", "agent-1", "cap", "dim", Instant.now(),
                        1, 1, 1.1, false, 1.0));
    }

    @Test
    void independenceSignalRejectsNaNWeight() {
        assertThrows(IllegalArgumentException.class, () ->
                new TrustObservabilitySignal.IndependenceSignal(
                        "tenant-1", "agent-1", "cap", "dim", Instant.now(),
                        1, 1, 0.5, false, Double.NaN));
    }

    @Test
    void independenceSignalAllowsNullCapabilityTag() {
        var signal = new TrustObservabilitySignal.IndependenceSignal(
                "tenant-1", "agent-1", null, null, Instant.now(),
                1, 1, 0.5, false, 1.0);
        assertNull(signal.capabilityTag());
        assertNull(signal.trustDimension());
    }

    @Test
    void diversitySignalWrapsAssessment() {
        var assessment = new EvidenceDiversityAssessment(3, 2, 1, 0, 0.0, 0,
                                                         Set.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        var signal = new TrustObservabilitySignal.DiversitySignal(
                "tenant-1", "agent-1", Instant.now(), assessment);
        assertEquals("tenant-1", signal.tenancyId());
        assertEquals("agent-1", signal.scoredAgentId());
        assertSame(assessment, signal.assessment());
        assertEquals(EvidenceDiversityLevel.DIVERSE, signal.assessment().unitDiversityLevel());
    }

    @Test
    void diversitySignalRejectsNullTenancyId() {
        var assessment = new EvidenceDiversityAssessment(1, 1, 0, 0, 0.0, 0,
                                                         Set.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySignal.DiversitySignal(
                        null, "agent-1", Instant.now(), assessment));
    }

    @Test
    void diversitySignalRejectsNullAssessment() {
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySignal.DiversitySignal(
                        "tenant-1", "agent-1", Instant.now(), null));
    }

    @Test
    void diversitySignalRejectsNullOccurredAt() {
        var assessment = new EvidenceDiversityAssessment(1, 1, 0, 0, 0.0, 0,
                                                         Set.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        assertThrows(NullPointerException.class, () ->
                new TrustObservabilitySignal.DiversitySignal(
                        "tenant-1", "agent-1", null, assessment));
    }
}
