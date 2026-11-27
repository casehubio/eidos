package io.casehub.eidos.api;

import java.util.List;
import java.util.Map;

public interface CrossUnitEvidenceAssessor {

    CrossUnitEvidenceAssessment assess(String tenancyId, String scoredAgentId,
                                       List<Map<String, Object>> snapshots);
}
