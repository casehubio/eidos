package io.casehub.eidos.org.runtime.trust;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityAssessor;
import io.casehub.eidos.api.DiversityAssessmentSource;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.ledger.api.model.LedgerAttestation;
import io.casehub.ledger.api.model.LedgerEntry;
import io.casehub.ledger.api.model.LedgerEntryType;
import io.casehub.platform.api.identity.ActorType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DiversityAssessmentTrustCallbackTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final EvidenceDiversityAssessor assessor = mock(EvidenceDiversityAssessor.class);
    private final DiversityAssessmentSource source   = mock(DiversityAssessmentSource.class);
    private final DiversityAssessmentTrustCallback callback =
            new DiversityAssessmentTrustCallback(assessor, source);

    @Test
    void callsAssessorAndRecordsResult() throws Exception {
        var assessment = new EvidenceDiversityAssessment(
                1, 2, 0, 3, 2.5, 3,
                Set.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        when(assessor.assess(eq("tenant-1"), eq("agent-1"), any())).thenReturn(assessment);

        var entry = ledgerEntry("agent-1", "tenant-1");
        var attestation = attestationWithSnapshot(Map.of("org-distance", 2));

        callback.afterActorComputation("agent-1", List.of(entry),
                Map.of(entry.id, List.of(attestation)));

        verify(assessor).assess(eq("tenant-1"), eq("agent-1"), any());
        verify(source).record("tenant-1", "agent-1", assessment);
    }

    @Test
    void parsesMultipleSnapshots() throws Exception {
        var assessment = EvidenceDiversityAssessment.UNKNOWN;
        when(assessor.assess(any(), any(), any())).thenReturn(assessment);

        var entry = ledgerEntry("agent-1", "tenant-1");
        var a1 = attestationWithSnapshot(Map.of("org-distance", 1));
        var a2 = attestationWithSnapshot(Map.of("org-distance", 3,
                "attestor-unit-ids", List.of("unit-a", "unit-b")));

        callback.afterActorComputation("agent-1", List.of(entry),
                Map.of(entry.id, List.of(a1, a2)));

        @SuppressWarnings("unchecked")
        var captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(assessor).assess(eq("tenant-1"), eq("agent-1"), captor.capture());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> snapshots = captor.getValue();
        assertThat(snapshots).hasSize(2);
    }

    @Test
    void skipsAttestationsWithNullSnapshot() throws Exception {
        var assessment = EvidenceDiversityAssessment.UNKNOWN;
        when(assessor.assess(any(), any(), any())).thenReturn(assessment);

        var entry = ledgerEntry("agent-1", "tenant-1");
        var a1 = new LedgerAttestation();
        a1.id = UUID.randomUUID();
        a1.relevanceSnapshot = null;

        var a2 = attestationWithSnapshot(Map.of("org-distance", 2));

        callback.afterActorComputation("agent-1", List.of(entry),
                Map.of(entry.id, List.of(a1, a2)));

        @SuppressWarnings("unchecked")
        var captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(assessor).assess(eq("tenant-1"), eq("agent-1"), captor.capture());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> snapshots = captor.getValue();
        assertThat(snapshots).hasSize(1);
    }

    @Test
    void skipsWhenNoDecisions() {
        callback.afterActorComputation("agent-1", List.of(), Map.of());
        verify(assessor, never()).assess(any(), any(), any());
        verify(source, never()).record(any(), any(), any());
    }

    @Test
    void skipsWhenNoAttestations() {
        var entry = ledgerEntry("agent-1", "tenant-1");
        callback.afterActorComputation("agent-1", List.of(entry), Map.of());
        verify(assessor, never()).assess(any(), any(), any());
        verify(source, never()).record(any(), any(), any());
    }

    @Test
    void usesTenancyIdFromFirstDecision() throws Exception {
        var assessment = EvidenceDiversityAssessment.UNKNOWN;
        when(assessor.assess(any(), any(), any())).thenReturn(assessment);

        var entry1 = ledgerEntry("agent-1", "tenant-a");
        var entry2 = ledgerEntry("agent-1", "tenant-a");
        var attestation = attestationWithSnapshot(Map.of("org-distance", 1));

        callback.afterActorComputation("agent-1", List.of(entry1, entry2),
                Map.of(entry1.id, List.of(attestation)));

        verify(assessor).assess(eq("tenant-a"), eq("agent-1"), any());
        verify(source).record(eq("tenant-a"), eq("agent-1"), eq(assessment));
    }

    private static LedgerEntry ledgerEntry(String actorId, String tenancyId) {
        var entry = new LedgerEntry() {};
        entry.id = UUID.randomUUID();
        entry.actorId = actorId;
        entry.tenancyId = tenancyId;
        entry.entryType = LedgerEntryType.EVENT;
        entry.actorType = ActorType.AGENT;
        entry.occurredAt = Instant.now();
        return entry;
    }

    private LedgerAttestation attestationWithSnapshot(Map<String, Object> snapshotData)
            throws Exception {
        var attestation = new LedgerAttestation();
        attestation.id = UUID.randomUUID();
        attestation.relevanceSnapshot = MAPPER.writeValueAsString(snapshotData);
        return attestation;
    }
}
