package io.casehub.eidos.api;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public record CoordinationAnalysisResult(
        Instant analysedAt,
        String tenancyId,
        Set<String> flaggedAttestorIds,
        List<CoordinationFinding> findings) {

    public CoordinationAnalysisResult {
        if (analysedAt == null) {
            throw new IllegalArgumentException("analysedAt must not be null");
        }
        if (flaggedAttestorIds == null) {
            flaggedAttestorIds = Set.of();
        }
        if (findings == null) {
            findings = List.of();
        }
    }
}
