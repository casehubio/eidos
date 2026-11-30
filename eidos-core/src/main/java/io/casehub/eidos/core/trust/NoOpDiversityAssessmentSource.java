package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.DiversityAssessmentSource;

public class NoOpDiversityAssessmentSource implements DiversityAssessmentSource {

    @Override
    public void record(String tenancyId, String agentId,
                       EvidenceDiversityAssessment assessment) {
    }

    @Override
    public EvidenceDiversityAssessment latestAssessment(String tenancyId, String agentId) {
        return EvidenceDiversityAssessment.UNKNOWN;
    }

    @Override
    public int maxObservedDistance(String tenancyId) {
        return 0;
    }
}
