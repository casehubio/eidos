package io.casehub.eidos.api;

public record DiversityBonusAppliedEvent(
        String tenancyId,
        String agentId,
        double trustScore,
        double diversityBonus,
        CrossUnitEvidenceAssessment assessment
) {}
