package io.casehub.eidos.org.runtime.trust;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityAssessor;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.eidos.api.TrustObservabilityCollector;
import io.casehub.eidos.api.TrustObservabilitySignal;
import io.casehub.platform.api.identity.ActorType;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class DefaultEvidenceDiversityAssessor implements EvidenceDiversityAssessor {

    private final int minCrossUnit;
    private final TrustObservabilityCollector observabilityCollector;


    public DefaultEvidenceDiversityAssessor(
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
    public EvidenceDiversityAssessment assess(String tenancyId, String scoredAgentId,
                                              List<Map<String, Object>> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            observabilityCollector.record(new TrustObservabilitySignal.DiversitySignal(
                    tenancyId, scoredAgentId, Instant.now(), EvidenceDiversityAssessment.UNKNOWN));
            return EvidenceDiversityAssessment.UNKNOWN;
        }

        int                     sameUnit        = 0, crossUnit = 0, unknown = 0;
        Set<String>             distinctUnits   = new HashSet<>();
        Map<ActorType, Integer> actorTypeCounts = new EnumMap<>(ActorType.class);
        double                  distanceSum     = 0.0;
        int                     distanceCount   = 0;
        int                     maxDistance     = 0;

        for (Map<String, Object> snapshot : snapshots) {
            int distance = SnapshotExtractionUtil.extractDistance(snapshot);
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

            List<String> unitIds = SnapshotExtractionUtil.extractUnitIds(snapshot);
            distinctUnits.addAll(unitIds);

            ActorType actorType = SnapshotExtractionUtil.extractActorType(snapshot);
            if (actorType != null) {
                actorTypeCounts.merge(actorType, 1, Integer::sum);
            }
        }

        double meanOrgDistance = distanceCount > 0 ? distanceSum / distanceCount : 0.0;

        EvidenceDiversityAssessment result;

        if (sameUnit == 0 && crossUnit == 0) {
            result = new EvidenceDiversityAssessment(0, 0, unknown,
                                                     distinctUnits.size(), meanOrgDistance, maxDistance,
                                                     Map.copyOf(actorTypeCounts), EvidenceDiversityLevel.UNKNOWN, List.of());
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

            result = new EvidenceDiversityAssessment(sameUnit, crossUnit, unknown,
                                                     distinctUnits.size(), meanOrgDistance, maxDistance,
                                                     Map.copyOf(actorTypeCounts), level, warnings);
        }

        observabilityCollector.record(new TrustObservabilitySignal.DiversitySignal(
                tenancyId, scoredAgentId, Instant.now(), result));

        return result;
    }
}
