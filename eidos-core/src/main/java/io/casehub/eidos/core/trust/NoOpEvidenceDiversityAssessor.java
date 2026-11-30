package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityAssessor;

import java.util.List;
import java.util.Map;

public class NoOpEvidenceDiversityAssessor implements EvidenceDiversityAssessor {

    @Override
    public EvidenceDiversityAssessment assess(String tenancyId, String scoredAgentId,
                                              List<Map<String, Object>> snapshots) {
        return EvidenceDiversityAssessment.UNKNOWN;
    }
}
