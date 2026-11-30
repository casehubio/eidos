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
        flaggedAttestorIds = flaggedAttestorIds == null ? Set.of() : Set.copyOf(flaggedAttestorIds);
        findings           = findings == null ? List.of() : List.copyOf(findings);
    }
}
