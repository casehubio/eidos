package io.casehub.eidos.api;

import java.time.Instant;

public record CoordinationAnalysisCompleted(
        String tenancyId,
        Instant completedAt,
        int dataPointsAnalysed,
        int ringsFound,
        int temporalClustersFound,
        int insularGroupsFound,
        int totalFlaggedAttestors) {
}
