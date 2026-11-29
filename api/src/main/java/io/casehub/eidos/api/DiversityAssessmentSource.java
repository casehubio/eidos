package io.casehub.eidos.api;

public interface DiversityAssessmentSource {

    void record(String tenancyId, String agentId,
                CrossUnitEvidenceAssessment assessment);

    CrossUnitEvidenceAssessment latestAssessment(String tenancyId, String agentId);

    int maxObservedDistance(String tenancyId);
}
