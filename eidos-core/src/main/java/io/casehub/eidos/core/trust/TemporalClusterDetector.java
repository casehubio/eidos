package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;
import io.casehub.ledger.api.model.AttestationVerdict;
import io.casehub.ledger.api.model.LedgerAttestation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class TemporalClusterDetector {

    private final Duration clusterWindow;
    private final int minClusterSize;

    public TemporalClusterDetector(Duration clusterWindow, int minClusterSize) {
        if (clusterWindow == null || clusterWindow.isNegative() || clusterWindow.isZero()) {
            throw new IllegalArgumentException("clusterWindow must be positive");
        }
        if (minClusterSize < 2) {
            throw new IllegalArgumentException("minClusterSize must be >= 2");
        }
        this.clusterWindow = clusterWindow;
        this.minClusterSize = minClusterSize;
    }

    public List<CoordinationFinding> detect(List<LedgerAttestation> attestations) {
        Map<UUID, List<LedgerAttestation>> byEntry = attestations.stream()
                .filter(a -> a.occurredAt != null)
                .collect(Collectors.groupingBy(a -> a.ledgerEntryId));

        List<CoordinationFinding> findings = new ArrayList<>();

        for (var entry : byEntry.entrySet()) {
            UUID entryId = entry.getKey();
            Map<AttestationVerdict, List<LedgerAttestation>> byVerdict =
                    entry.getValue().stream()
                            .collect(Collectors.groupingBy(a -> a.verdict));

            for (var verdictGroup : byVerdict.values()) {
                List<LedgerAttestation> sorted = verdictGroup.stream()
                        .sorted(Comparator.comparing(a -> a.occurredAt))
                        .toList();

                findings.addAll(findClusters(entryId, sorted));
            }
        }
        return findings;
    }

    private List<CoordinationFinding> findClusters(UUID entryId,
                                                    List<LedgerAttestation> sorted) {
        List<CoordinationFinding> results = new ArrayList<>();
        if (sorted.size() < minClusterSize) return results;

        int windowStart = 0;
        int bestStart = -1;
        int bestEnd = -1;

        for (int windowEnd = 0; windowEnd < sorted.size(); windowEnd++) {
            while (Duration.between(
                    sorted.get(windowStart).occurredAt,
                    sorted.get(windowEnd).occurredAt).compareTo(clusterWindow) > 0) {
                windowStart++;
            }
            int windowSize = windowEnd - windowStart + 1;
            if (windowSize >= minClusterSize) {
                if (bestStart == -1 || windowSize > (bestEnd - bestStart + 1)) {
                    bestStart = windowStart;
                    bestEnd = windowEnd;
                }
            }
        }

        if (bestStart >= 0) {
            Set<String> participants = new LinkedHashSet<>();
            for (int i = bestStart; i <= bestEnd; i++) {
                participants.add(sorted.get(i).attestorId);
            }
            if (participants.size() >= minClusterSize) {
                Duration span = Duration.between(
                        sorted.get(bestStart).occurredAt,
                        sorted.get(bestEnd).occurredAt);
                results.add(new CoordinationFinding(
                        CoordinationPattern.TEMPORAL_CLUSTER,
                        participants,
                        new CoordinationEvidence.TemporalClusterEvidence(
                                entryId, participants.size(), span)));
            }
        }
        return results;
    }
}
