package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InsularGroupDetectorTest {

    private final InsularGroupDetector detector = new InsularGroupDetector(3, 2, 0.8);

    @Test
    void emptyGraphReturnsNoFindings() {
        assertTrue(detector.detect(Map.of(), Map.of()).isEmpty());
    }

    @Test
    void groupBelowMinSizeNotDetected() {
        var graph = Map.of(
                "A", Map.of("B", 3L),
                "B", Map.of("A", 3L));
        var totals = Map.of("A", 3L, "B", 3L);
        assertTrue(detector.detect(graph, totals).isEmpty());
    }

    @Test
    void detectsFullyInsularGroupOfThree() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L),
                "B", Map.of("A", 3L, "C", 3L),
                "C", Map.of("A", 3L, "B", 3L));
        var totals = Map.of("A", 6L, "B", 6L, "C", 6L);
        List<CoordinationFinding> findings = detector.detect(graph, totals);
        assertEquals(1, findings.size());
        assertEquals(CoordinationPattern.INSULAR_GROUP, findings.getFirst().pattern());
        assertEquals(3, findings.getFirst().participantIds().size());
    }

    @Test
    void groupWithLowInsularityNotDetected() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L, "X", 10L),
                "B", Map.of("A", 3L, "C", 3L, "Y", 10L),
                "C", Map.of("A", 3L, "B", 3L, "Z", 10L));
        var totals = Map.of("A", 16L, "B", 16L, "C", 16L);
        assertTrue(detector.detect(graph, totals).isEmpty());
    }

    @Test
    void peripheralConnectorStrippedByKCore() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L, "D", 2L),
                "B", Map.of("A", 3L, "C", 3L),
                "C", Map.of("A", 3L, "B", 3L),
                "D", Map.of("A", 2L));
        var totals = Map.of("A", 8L, "B", 6L, "C", 6L, "D", 50L);
        List<CoordinationFinding> findings = detector.detect(graph, totals);
        assertEquals(1, findings.size());
        assertEquals(3, findings.getFirst().participantIds().size());
        assertFalse(findings.getFirst().participantIds().contains("D"));
    }

    @Test
    void evidenceContainsInsularityAndCounts() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L),
                "B", Map.of("A", 3L, "C", 3L),
                "C", Map.of("A", 3L, "B", 3L));
        var totals = Map.of("A", 6L, "B", 6L, "C", 6L);
        List<CoordinationFinding> findings = detector.detect(graph, totals);
        assertEquals(1, findings.size());
        var evidence = (CoordinationEvidence.InsularGroupEvidence) findings.getFirst().evidence();
        assertEquals(1.0, evidence.insularity(), 0.001);
        assertEquals(3, evidence.groupSize());
    }
}
