package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;
import io.casehub.ledger.api.model.AttestationVerdict;
import io.casehub.ledger.api.model.LedgerAttestation;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TemporalClusterDetectorTest {

    private final TemporalClusterDetector detector =
            new TemporalClusterDetector(Duration.ofSeconds(60), 3);

    @Test
    void emptyAttestationsReturnsNoFindings() {
        assertTrue(detector.detect(List.of()).isEmpty());
    }

    @Test
    void noClusterWhenTooFewAttestors() {
        UUID entryId = UUID.randomUUID();
        Instant now = Instant.now();
        List<LedgerAttestation> atts = List.of(
                attestation(entryId, "A", AttestationVerdict.ENDORSED, now),
                attestation(entryId, "B", AttestationVerdict.ENDORSED, now.plusSeconds(5)));
        assertTrue(detector.detect(atts).isEmpty());
    }

    @Test
    void detectsClusterOfThreeWithinWindow() {
        UUID entryId = UUID.randomUUID();
        Instant now = Instant.now();
        List<LedgerAttestation> atts = List.of(
                attestation(entryId, "A", AttestationVerdict.ENDORSED, now),
                attestation(entryId, "B", AttestationVerdict.ENDORSED, now.plusSeconds(10)),
                attestation(entryId, "C", AttestationVerdict.ENDORSED, now.plusSeconds(20)));
        List<CoordinationFinding> findings = detector.detect(atts);
        assertEquals(1, findings.size());
        assertEquals(CoordinationPattern.TEMPORAL_CLUSTER, findings.getFirst().pattern());
        assertEquals(3, findings.getFirst().participantIds().size());
    }

    @Test
    void noClusterWhenSpanExceedsWindow() {
        UUID entryId = UUID.randomUUID();
        Instant now = Instant.now();
        List<LedgerAttestation> atts = List.of(
                attestation(entryId, "A", AttestationVerdict.ENDORSED, now),
                attestation(entryId, "B", AttestationVerdict.ENDORSED, now.plusSeconds(30)),
                attestation(entryId, "C", AttestationVerdict.ENDORSED, now.plusSeconds(90)));
        assertTrue(detector.detect(atts).isEmpty());
    }

    @Test
    void mixedVerdictsNotClustered() {
        UUID entryId = UUID.randomUUID();
        Instant now = Instant.now();
        List<LedgerAttestation> atts = List.of(
                attestation(entryId, "A", AttestationVerdict.ENDORSED, now),
                attestation(entryId, "B", AttestationVerdict.CHALLENGED, now.plusSeconds(5)),
                attestation(entryId, "C", AttestationVerdict.ENDORSED, now.plusSeconds(10)));
        assertTrue(detector.detect(atts).isEmpty());
    }

    @Test
    void evidenceContainsClusterSizeAndSpan() {
        UUID entryId = UUID.randomUUID();
        Instant now = Instant.now();
        List<LedgerAttestation> atts = List.of(
                attestation(entryId, "A", AttestationVerdict.ENDORSED, now),
                attestation(entryId, "B", AttestationVerdict.ENDORSED, now.plusSeconds(10)),
                attestation(entryId, "C", AttestationVerdict.ENDORSED, now.plusSeconds(25)));
        List<CoordinationFinding> findings = detector.detect(atts);
        assertEquals(1, findings.size());
        var evidence = (CoordinationEvidence.TemporalClusterEvidence) findings.getFirst().evidence();
        assertEquals(entryId, evidence.ledgerEntryId());
        assertEquals(3, evidence.clusterSize());
        assertEquals(Duration.ofSeconds(25), evidence.span());
    }

    private static LedgerAttestation attestation(UUID entryId, String attestorId,
                                                  AttestationVerdict verdict, Instant occurredAt) {
        LedgerAttestation att = new LedgerAttestation();
        att.id = UUID.randomUUID();
        att.ledgerEntryId = entryId;
        att.attestorId = attestorId;
        att.verdict = verdict;
        att.occurredAt = occurredAt;
        return att;
    }
}
