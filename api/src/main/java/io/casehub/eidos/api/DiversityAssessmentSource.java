package io.casehub.eidos.api;

public interface DiversityAssessmentSource {

    void record(String tenancyId, String agentId,
                EvidenceDiversityAssessment assessment);

    EvidenceDiversityAssessment latestAssessment(String tenancyId, String agentId);

    int maxObservedDistance(String tenancyId);
}
