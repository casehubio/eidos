package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CrossUnitEvidenceAssessment;
import io.casehub.eidos.api.DiversityAssessmentSource;

public class NoOpDiversityAssessmentSource implements DiversityAssessmentSource {

    @Override
    public void record(String tenancyId, String agentId,
                       CrossUnitEvidenceAssessment assessment) {
    }

    @Override
    public CrossUnitEvidenceAssessment latestAssessment(String tenancyId, String agentId) {
        return CrossUnitEvidenceAssessment.UNKNOWN;
    }

    @Override
    public int maxObservedDistance(String tenancyId) {
        return 0;
    }
}
