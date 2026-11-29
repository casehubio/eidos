package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RingDetectorTest {

    private final RingDetector detector = new RingDetector(3, 5, 2);

    @Test
    void emptyGraphReturnsNoFindings() {
        List<CoordinationFinding> findings = detector.detect(Map.of());
        assertTrue(findings.isEmpty());
    }

    @Test
    void acyclicGraphReturnsNoFindings() {
        var graph = Map.of(
                "A", Map.of("B", 3L),
                "B", Map.of("C", 3L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertTrue(findings.isEmpty());
    }

    @Test
    void detectsLengthThreeRing() {
        var graph = Map.of(
                "A", Map.of("B", 3L),
                "B", Map.of("C", 3L),
                "C", Map.of("A", 3L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertEquals(1, findings.size());
        assertEquals(CoordinationPattern.RING_ENDORSEMENT, findings.getFirst().pattern());
        assertEquals(Set.of("A", "B", "C"), findings.getFirst().participantIds());
    }

    @Test
    void lengthTwoRingFilteredByMinRingLength() {
        var graph = Map.of(
                "A", Map.of("B", 5L),
                "B", Map.of("A", 5L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertTrue(findings.isEmpty());
    }

    @Test
    void ringExceedingMaxDepthNotDetected() {
        var graph = Map.of(
                "A", Map.of("B", 3L),
                "B", Map.of("C", 3L),
                "C", Map.of("D", 3L),
                "D", Map.of("E", 3L),
                "E", Map.of("F", 3L),
                "F", Map.of("A", 3L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertTrue(findings.isEmpty());
    }

    @Test
    void edgeBelowMinEndorsementsFiltered() {
        var graph = Map.of(
                "A", Map.of("B", 1L),
                "B", Map.of("C", 3L),
                "C", Map.of("A", 3L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertTrue(findings.isEmpty());
    }

    @Test
    void duplicateRingsDeduplicatedByCanonicalForm() {
        var graph = Map.of(
                "A", Map.of("B", 3L),
                "B", Map.of("C", 3L),
                "C", Map.of("A", 3L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertEquals(1, findings.size());
    }

    @Test
    void ringEvidenceContainsMinEdgeCount() {
        var graph = Map.of(
                "A", Map.of("B", 5L),
                "B", Map.of("C", 2L),
                "C", Map.of("A", 10L));
        List<CoordinationFinding> findings = detector.detect(graph);
        assertEquals(1, findings.size());
        var evidence = (CoordinationEvidence.RingEvidence) findings.getFirst().evidence();
        assertEquals(2L, evidence.minEdgeCount());
    }
}
