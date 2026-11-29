package io.casehub.eidos.org.runtime.trust;

import io.casehub.eidos.api.CrossUnitEvidenceAssessment;
import io.casehub.eidos.api.CrossUnitEvidenceAssessor;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.eidos.api.TrustObservabilityCollector;
import io.casehub.eidos.api.TrustObservabilitySignal;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class DefaultCrossUnitEvidenceAssessor implements CrossUnitEvidenceAssessor {

    private final int minCrossUnit;
    private final TrustObservabilityCollector observabilityCollector;


    public DefaultCrossUnitEvidenceAssessor(
            @ConfigProperty(name = "casehub.eidos.trust.diversity.min-cross-unit",
                            defaultValue = "2")
            int minCrossUnit,
            TrustObservabilityCollector observabilityCollector) {
        if (minCrossUnit < 1) {
            throw new IllegalArgumentException(
                    "minCrossUnit must be >= 1, got: " + minCrossUnit);
        }
        this.minCrossUnit = minCrossUnit;
        this.observabilityCollector = observabilityCollector;
    }

    @Override
    public CrossUnitEvidenceAssessment assess(String tenancyId, String scoredAgentId,
                                              List<Map<String, Object>> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            observabilityCollector.record(new TrustObservabilitySignal.DiversitySignal(
                    tenancyId, scoredAgentId, Instant.now(), CrossUnitEvidenceAssessment.UNKNOWN));
            return CrossUnitEvidenceAssessment.UNKNOWN;
        }

        int         sameUnit      = 0, crossUnit = 0, unknown = 0;
        Set<String> distinctUnits = new HashSet<>();
        double      distanceSum   = 0.0;
        int         distanceCount = 0;
        int         maxDistance   = 0;

        for (Map<String, Object> snapshot : snapshots) {
            int distance = OrgDistanceUtil.extractDistance(snapshot);
            if (distance == 1) {
                sameUnit++;
            } else if (distance > 1) {
                crossUnit++;
            } else {
                unknown++;
            }

            if (distance > 0) {
                distanceSum += distance;
                distanceCount++;
                maxDistance = Math.max(maxDistance, distance);
            }

            List<String> unitIds = OrgDistanceUtil.extractUnitIds(snapshot);
            distinctUnits.addAll(unitIds);
        }

        double meanOrgDistance = distanceCount > 0 ? distanceSum / distanceCount : 0.0;

        CrossUnitEvidenceAssessment result;

        if (sameUnit == 0 && crossUnit == 0) {
            result = new CrossUnitEvidenceAssessment(0, 0, unknown,
                                                     distinctUnits.size(), meanOrgDistance, maxDistance,
                                                     EvidenceDiversityLevel.UNKNOWN, List.of());
        } else {
            EvidenceDiversityLevel level = crossUnit >= minCrossUnit
                                           ? EvidenceDiversityLevel.DIVERSE
                                           : EvidenceDiversityLevel.HOMOGENEOUS;

            List<String> warnings = new ArrayList<>();
            if (level == EvidenceDiversityLevel.HOMOGENEOUS) {
                int total = sameUnit + crossUnit;
                warnings.add("cross-unit: " + crossUnit + "/" + total
                             + " (threshold: " + minCrossUnit + ")");
            }

            result = new CrossUnitEvidenceAssessment(sameUnit, crossUnit, unknown,
                                                     distinctUnits.size(), meanOrgDistance, maxDistance,
                                                     level, warnings);
        }

        observabilityCollector.record(new TrustObservabilitySignal.DiversitySignal(
                tenancyId, scoredAgentId, Instant.now(), result));

        return result;
    }
}
