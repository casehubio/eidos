package io.casehub.eidos.examples;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationPattern;
import io.casehub.eidos.core.trust.InsularGroupDetector;
import io.casehub.eidos.core.trust.RingDetector;
import io.casehub.eidos.core.trust.TemporalClusterDetector;
import io.casehub.eidos.memory.InMemoryCoordinationResultStore;
import io.casehub.ledger.api.model.AttestationVerdict;
import io.casehub.ledger.api.model.LedgerAttestation;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class CoordinationDetectionScenarioTest {

    @Test
    void ringDetection_threeAgentRing_twoInnocent() {
        var graph = Map.of(
                "A", Map.of("B", 5L, "D", 2L),
                "B", Map.of("C", 5L, "E", 2L),
                "C", Map.of("A", 5L, "D", 2L),
                "D", Map.of("E", 3L),
                "E", Map.of("D", 3L));

        var detector = new RingDetector(3, 5, 2);
        var findings = detector.detect(graph);

        assertEquals(1, findings.size());
        assertEquals(CoordinationPattern.RING_ENDORSEMENT, findings.getFirst().pattern());
        assertEquals(Set.of("A", "B", "C"), findings.getFirst().participantIds());
    }

    @Test
    void temporalClustering_fourAttestorsWithinTenSeconds() {
        UUID entryId = UUID.randomUUID();
        Instant base = Instant.parse("2026-11-29T12:00:00Z");
        List<LedgerAttestation> atts = List.of(
                att(entryId, "A", AttestationVerdict.ENDORSED, base),
                att(entryId, "B", AttestationVerdict.ENDORSED, base.plusSeconds(2)),
                att(entryId, "C", AttestationVerdict.ENDORSED, base.plusSeconds(5)),
                att(entryId, "D", AttestationVerdict.ENDORSED, base.plusSeconds(8)));

        var detector = new TemporalClusterDetector(Duration.ofSeconds(60), 3);
        var findings = detector.detect(atts);

        assertEquals(1, findings.size());
        assertEquals(CoordinationPattern.TEMPORAL_CLUSTER, findings.getFirst().pattern());
        assertEquals(4, findings.getFirst().participantIds().size());
    }

    @Test
    void insularGroup_closedGroupOfFour() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L, "D", 3L),
                "B", Map.of("A", 3L, "C", 3L, "D", 3L),
                "C", Map.of("A", 3L, "B", 3L, "D", 3L),
                "D", Map.of("A", 3L, "B", 3L, "C", 3L));
        var totals = Map.of("A", 9L, "B", 9L, "C", 9L, "D", 9L);

        var detector = new InsularGroupDetector(3, 2, 0.8);
        var findings = detector.detect(graph, totals);

        assertEquals(1, findings.size());
        assertEquals(CoordinationPattern.INSULAR_GROUP, findings.getFirst().pattern());
        assertEquals(4, findings.getFirst().participantIds().size());
    }

    @Test
    void legitimateTeam_highButSubThreshold_notFlagged() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L, "X", 3L),
                "B", Map.of("A", 3L, "C", 3L, "Y", 3L),
                "C", Map.of("A", 3L, "B", 3L, "Z", 3L));
        var totals = Map.of("A", 9L, "B", 9L, "C", 9L);

        var detector = new InsularGroupDetector(3, 2, 0.8);
        var findings = detector.detect(graph, totals);

        assertTrue(findings.isEmpty());
    }

    @Test
    void endToEnd_storeAndQuery() {
        var resultStore = new InMemoryCoordinationResultStore();

        var graph = Map.of(
                "A", Map.of("B", 5L),
                "B", Map.of("C", 5L),
                "C", Map.of("A", 5L));
        var ringDetector = new RingDetector(3, 5, 2);
        var findings = ringDetector.detect(graph);

        Set<String> flagged = findings.stream()
                .flatMap(f -> f.participantIds().stream())
                .collect(Collectors.toSet());
        resultStore.store("t1", new CoordinationAnalysisResult(
                Instant.now(), "t1", flagged, findings));

        assertTrue(resultStore.isFlaggedAsCoordinated("A", "t1"));
        assertTrue(resultStore.isFlaggedAsCoordinated("B", "t1"));
        assertTrue(resultStore.isFlaggedAsCoordinated("C", "t1"));
        assertFalse(resultStore.isFlaggedAsCoordinated("D", "t1"));
    }

    @Test
    void peripheralConnectorDoesNotHideInsularGroup() {
        var graph = Map.of(
                "A", Map.of("B", 3L, "C", 3L, "D", 2L),
                "B", Map.of("A", 3L, "C", 3L),
                "C", Map.of("A", 3L, "B", 3L),
                "D", Map.of("A", 2L));
        var totals = Map.of("A", 8L, "B", 6L, "C", 6L, "D", 50L);

        var detector = new InsularGroupDetector(3, 2, 0.8);
        var findings = detector.detect(graph, totals);

        assertEquals(1, findings.size());
        assertEquals(Set.of("A", "B", "C"), findings.getFirst().participantIds());
        assertFalse(findings.getFirst().participantIds().contains("D"));
    }

    private static LedgerAttestation att(UUID entryId, String attestorId,
                                          AttestationVerdict verdict, Instant at) {
        LedgerAttestation a = new LedgerAttestation();
        a.id = UUID.randomUUID();
        a.ledgerEntryId = entryId;
        a.attestorId = attestorId;
        a.verdict = verdict;
        a.occurredAt = at;
        return a;
    }
}
