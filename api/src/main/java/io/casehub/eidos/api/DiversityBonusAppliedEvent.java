package io.casehub.eidos.api;

import java.util.Objects;

public record DiversityBonusAppliedEvent(
        String tenancyId,
        String agentId,
        double trustScore,
        double diversityBonus,
        CrossUnitEvidenceAssessment assessment
) {
    public DiversityBonusAppliedEvent {
        Objects.requireNonNull(tenancyId, "tenancyId");
        Objects.requireNonNull(agentId, "agentId");
        Objects.requireNonNull(assessment, "assessment");
    }
}
