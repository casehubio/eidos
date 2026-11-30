package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.CrossUnitEvidenceAssessor;

import java.util.List;
import java.util.Map;

public class NoOpCrossUnitEvidenceAssessor implements CrossUnitEvidenceAssessor {

    @Override
    public EvidenceDiversityAssessment assess(String tenancyId, String scoredAgentId,
                                              List<Map<String, Object>> snapshots) {
        return EvidenceDiversityAssessment.UNKNOWN;
    }
}
